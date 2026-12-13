#include <inttypes.h>
#include <stdarg.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "esp_idf_version.h"
#include "esp_log.h"
#include "esp_timer.h"
#include "esp_wifi.h"
#include "freertos/FreeRTOS.h"
#include "freertos/queue.h"
#include "freertos/semphr.h"
#include "freertos/task.h"
#include "nvs_flash.h"
#include "sdkconfig.h"

#include "wifisense_config.h"

#if !CONFIG_IDF_TARGET_ESP32C6
#error "The receiver project must be built for ESP32-C6."
#endif

#define CSI_QUEUE_DEPTH 64
#define CSI_SAMPLE_MAX_BYTES 1024
#define DATA_LINE_BUFFER_SIZE 8192
#define CSI_DIAGNOSTIC_LIMIT 20
#define CSI_LINE_FIXED_MAX_BYTES (20 + 10 + 4 + 4 + 1 + 10 + 3 + 17 + 7)
#define CSI_LINE_MAX_ENCODED_BYTES \
    (CSI_LINE_FIXED_MAX_BYTES + (CSI_SAMPLE_MAX_BYTES * 5) + 1 + 1)
_Static_assert(DATA_LINE_BUFFER_SIZE >= CSI_LINE_MAX_ENCODED_BYTES,
               "CSI line buffer is too small for the maximum CSI sample");

typedef struct {
    uint64_t timestamp_ms;
    uint32_t fw_seq;
    int8_t rssi_dbm;
    uint16_t csi_len;
    uint8_t first_word_invalid;
    uint8_t channel;
    uint8_t src_mac[6];
    int8_t csi[];
} csi_sample_t;

typedef struct {
    uint32_t callbacks;
    uint32_t mac_pass;
    uint32_t queued;
    uint32_t dropped;
    uint32_t oversize;
    uint32_t serial_sent;
    uint16_t max_csi_len;
    uint32_t rx_from_tx_mgmt;
    uint32_t rx_from_tx_beacon;
    uint32_t rx_from_tx_data;
    uint32_t rx_from_tx_ctrl;
    uint8_t rx_from_tx_mgmt_rate;
    uint8_t rx_from_tx_mgmt_format;
    uint8_t rx_from_tx_data_rate;
    uint8_t rx_from_tx_data_format;
    uint8_t rx_from_tx_ctrl_rate;
    uint8_t rx_from_tx_ctrl_format;
} receiver_counters_t;

typedef struct {
    uint64_t timestamp_ms;
    uint8_t source_mac[6];
    int8_t rssi_dbm;
    uint16_t csi_len;
    uint8_t rate;
    uint8_t channel;
    uint8_t second_channel;
    uint8_t cur_bb_format;
    uint8_t cur_single_mpdu;
    uint8_t channel_estimate_valid;
    uint16_t channel_estimate_len;
    uint8_t rx_state;
} csi_diagnostic_t;

static const char *TAG = "wifisense_rx";
static const uint8_t s_tx_mac[6] = WIFISENSE_TX_AP_MAC_BYTES;
static QueueHandle_t s_csi_queue;
static SemaphoreHandle_t s_serial_mutex;
static portMUX_TYPE s_counter_mux = portMUX_INITIALIZER_UNLOCKED;
static receiver_counters_t s_counters;
static uint32_t s_fw_seq;
static uint8_t s_rx_mac[6];
static char s_data_line[DATA_LINE_BUFFER_SIZE];
static uint8_t s_diag_count;
static uint8_t s_diag_printed;
static csi_diagnostic_t s_csi_diagnostics[CSI_DIAGNOSTIC_LIMIT];
static receiver_counters_t s_previous_meta;
static uint64_t s_previous_meta_ms;

static const wifi_csi_config_t s_csi_config = {
    .enable = 1,
    .acquire_csi_legacy = 1,
    .acquire_csi_ht20 = 1,
    .acquire_csi_ht40 = 0,
    .acquire_csi_su = 0,
    .acquire_csi_mu = 0,
    .acquire_csi_dcm = 0,
    .acquire_csi_beamformed = 0,
    .acquire_csi_he_stbc = ESP_CSI_ACQUIRE_STBC_HELTF1,
    .val_scale_cfg = 0,
    .dump_ack_en = 0,
};

static void csi_callback(void *ctx, wifi_csi_info_t *data);
static void promiscuous_callback(void *buf, wifi_promiscuous_pkt_type_t type);
static void start_sniffer(void);

static uint64_t boot_time_ms(void)
{
    return (uint64_t)(esp_timer_get_time() / 1000);
}

static void counter_increment(uint32_t *counter)
{
    portENTER_CRITICAL(&s_counter_mux);
    (*counter)++;
    portEXIT_CRITICAL(&s_counter_mux);
}

static receiver_counters_t counters_snapshot(void)
{
    receiver_counters_t snapshot;
    portENTER_CRITICAL(&s_counter_mux);
    snapshot = s_counters;
    portEXIT_CRITICAL(&s_counter_mux);
    return snapshot;
}

static void print_event(const char *type, const char *details)
{
    xSemaphoreTake(s_serial_mutex, portMAX_DELAY);
    printf("#EVENT,timestamp_ms=%" PRIu64 ",type=%s,%s\n",
           boot_time_ms(), type, details);
    fflush(stdout);
    xSemaphoreGive(s_serial_mutex);
}

static bool control_subtype_has_transmitter_address(uint8_t subtype)
{
    return subtype == 0x08 || subtype == 0x09 || subtype == 0x0a ||
           subtype == 0x0b || subtype == 0x0e || subtype == 0x0f;
}

static void promiscuous_callback(void *buf, wifi_promiscuous_pkt_type_t type)
{
    if (buf == NULL ||
        (type != WIFI_PKT_MGMT && type != WIFI_PKT_DATA &&
         type != WIFI_PKT_CTRL)) {
        return;
    }

    const wifi_promiscuous_pkt_t *packet =
        (const wifi_promiscuous_pkt_t *)buf;
    const uint8_t *frame = packet->payload;
    const uint16_t frame_len = packet->rx_ctrl.sig_len;
    if (frame_len < 2) {
        return;
    }

    const uint8_t subtype = (frame[0] >> 4) & 0x0f;
    const uint8_t *transmitter_mac = NULL;
    if (type == WIFI_PKT_MGMT || type == WIFI_PKT_DATA) {
        if (frame_len < 16) {
            return;
        }
        transmitter_mac = &frame[10];
    } else {
        if (!control_subtype_has_transmitter_address(subtype) ||
            frame_len < 16) {
            return;
        }
        transmitter_mac = &frame[10];
    }

    if (memcmp(transmitter_mac, s_tx_mac, sizeof(s_tx_mac)) != 0) {
        return;
    }

    portENTER_CRITICAL(&s_counter_mux);
    if (type == WIFI_PKT_MGMT) {
        s_counters.rx_from_tx_mgmt++;
        s_counters.rx_from_tx_mgmt_rate = packet->rx_ctrl.rate;
        s_counters.rx_from_tx_mgmt_format = packet->rx_ctrl.cur_bb_format;
        if (subtype == 0x08) {
            s_counters.rx_from_tx_beacon++;
        }
    } else if (type == WIFI_PKT_DATA) {
        s_counters.rx_from_tx_data++;
        s_counters.rx_from_tx_data_rate = packet->rx_ctrl.rate;
        s_counters.rx_from_tx_data_format = packet->rx_ctrl.cur_bb_format;
    } else {
        s_counters.rx_from_tx_ctrl++;
        s_counters.rx_from_tx_ctrl_rate = packet->rx_ctrl.rate;
        s_counters.rx_from_tx_ctrl_format = packet->rx_ctrl.cur_bb_format;
    }
    portEXIT_CRITICAL(&s_counter_mux);
}

static void csi_callback(void *ctx, wifi_csi_info_t *data)
{
    (void)ctx;

    portENTER_CRITICAL(&s_counter_mux);
    s_counters.callbacks++;
    if (data != NULL && s_diag_count < CSI_DIAGNOSTIC_LIMIT) {
        csi_diagnostic_t *diag = &s_csi_diagnostics[s_diag_count++];
        diag->timestamp_ms = boot_time_ms();
        memcpy(diag->source_mac, data->mac, sizeof(diag->source_mac));
        diag->rssi_dbm = data->rx_ctrl.rssi;
        diag->csi_len = data->len;
        diag->rate = data->rx_ctrl.rate;
        diag->channel = data->rx_ctrl.channel;
        diag->second_channel = data->rx_ctrl.second;
        diag->cur_bb_format = data->rx_ctrl.cur_bb_format;
        diag->cur_single_mpdu = data->rx_ctrl.cur_single_mpdu;
        diag->channel_estimate_valid =
            data->rx_ctrl.rx_channel_estimate_info_vld;
        diag->channel_estimate_len = data->rx_ctrl.rx_channel_estimate_len;
        diag->rx_state = data->rx_ctrl.rx_state;
    }
    portEXIT_CRITICAL(&s_counter_mux);

    if (data == NULL) {
        counter_increment(&s_counters.dropped);
        return;
    }

    if (memcmp(data->mac, s_tx_mac, sizeof(s_tx_mac)) != 0) {
        return;
    }

    portENTER_CRITICAL(&s_counter_mux);
    s_counters.mac_pass++;
    const uint32_t sequence = ++s_fw_seq;
    if (data->len > s_counters.max_csi_len) {
        s_counters.max_csi_len = data->len;
    }
    portEXIT_CRITICAL(&s_counter_mux);

    if (data->buf == NULL || data->len == 0) {
        counter_increment(&s_counters.dropped);
        return;
    }

    if (data->len > CSI_SAMPLE_MAX_BYTES) {
        portENTER_CRITICAL(&s_counter_mux);
        s_counters.oversize++;
        s_counters.dropped++;
        portEXIT_CRITICAL(&s_counter_mux);
        return;
    }

    csi_sample_t *sample = malloc(sizeof(*sample) + data->len);
    if (sample == NULL) {
        counter_increment(&s_counters.dropped);
        return;
    }

    sample->timestamp_ms = boot_time_ms();
    sample->fw_seq = sequence;
    sample->rssi_dbm = data->rx_ctrl.rssi;
    sample->csi_len = data->len;
    sample->first_word_invalid = data->first_word_invalid ? 1 : 0;
    sample->channel = data->rx_ctrl.channel;
    memcpy(sample->src_mac, data->mac, sizeof(sample->src_mac));
    memcpy(sample->csi, data->buf, data->len);

    if (xQueueSend(s_csi_queue, &sample, 0) != pdTRUE) {
        free(sample);
        counter_increment(&s_counters.dropped);
        return;
    }

    counter_increment(&s_counters.queued);
}

static void start_sniffer(void)
{
    const wifi_promiscuous_filter_t filter = {
        .filter_mask = WIFI_PROMIS_FILTER_MASK_MGMT |
                       WIFI_PROMIS_FILTER_MASK_DATA |
                       WIFI_PROMIS_FILTER_MASK_CTRL,
    };
    ESP_ERROR_CHECK(esp_wifi_set_promiscuous_filter(&filter));
    ESP_ERROR_CHECK(esp_wifi_set_promiscuous_rx_cb(promiscuous_callback));
    ESP_ERROR_CHECK(esp_wifi_set_promiscuous(true));
    ESP_ERROR_CHECK(esp_wifi_set_csi_rx_cb(csi_callback, NULL));
    ESP_ERROR_CHECK(esp_wifi_set_csi_config(&s_csi_config));
    ESP_ERROR_CHECK(esp_wifi_set_csi(true));
    print_event("sniffer_ready",
                "reason=unassociated,channel=6,promiscuous_filter=mgmt_data_ctrl,csi=enabled");
}

static bool append_format(char *buffer, size_t capacity, size_t *used,
                          const char *format, ...)
{
    if (*used >= capacity) {
        return false;
    }

    va_list args;
    va_start(args, format);
    const int written = vsnprintf(buffer + *used, capacity - *used,
                                  format, args);
    va_end(args);

    if (written < 0 || (size_t)written >= capacity - *used) {
        return false;
    }
    *used += (size_t)written;
    return true;
}

static bool write_sample(csi_sample_t *sample, uint32_t sample_number)
{
    size_t used = 0;

    if (sample == NULL || sample->csi_len > CSI_SAMPLE_MAX_BYTES) {
        return false;
    }

    if (!append_format(s_data_line, sizeof(s_data_line), &used,
                       "%" PRIu64 ",%u,%d,%u,%u,%u,%u,"
                       "%02x:%02x:%02x:%02x:%02x:%02x",
                       sample->timestamp_ms, sample_number,
                       sample->rssi_dbm, sample->csi_len,
                       sample->first_word_invalid, sample->fw_seq,
                       sample->channel, sample->src_mac[0], sample->src_mac[1],
                       sample->src_mac[2], sample->src_mac[3],
                       sample->src_mac[4], sample->src_mac[5])) {
        return false;
    }

    for (uint16_t i = 0; i < sample->csi_len; i++) {
        if (!append_format(s_data_line, sizeof(s_data_line), &used,
                           ",%d", sample->csi[i])) {
            return false;
        }
    }

    if (!append_format(s_data_line, sizeof(s_data_line), &used, "\n")) {
        return false;
    }

    xSemaphoreTake(s_serial_mutex, portMAX_DELAY);
    const size_t written = fwrite(s_data_line, 1, used, stdout);
    const int flush_result = fflush(stdout);
    xSemaphoreGive(s_serial_mutex);
    return written == used && flush_result == 0;
}

static void print_pending_csi_diagnostics(void)
{
    for (;;) {
        csi_diagnostic_t diag;

        portENTER_CRITICAL(&s_counter_mux);
        if (s_diag_printed >= s_diag_count) {
            portEXIT_CRITICAL(&s_counter_mux);
            return;
        }
        diag = s_csi_diagnostics[s_diag_printed++];
        portEXIT_CRITICAL(&s_counter_mux);

        xSemaphoreTake(s_serial_mutex, portMAX_DELAY);
        printf("#DIAG,timestamp_ms=%" PRIu64
               ",src_mac=%02x:%02x:%02x:%02x:%02x:%02x"
               ",rssi_dbm=%d,csi_len=%u,rate=%u,sig_mode=na,cwb=na,ampdu=na"
               ",channel=%u,second_channel=%u,cur_bb_format=%u"
               ",cur_single_mpdu=%u,rx_channel_estimate_info_vld=%u"
               ",rx_channel_estimate_len=%u,rx_state=%u\n",
               diag.timestamp_ms, diag.source_mac[0], diag.source_mac[1],
               diag.source_mac[2], diag.source_mac[3], diag.source_mac[4],
               diag.source_mac[5], diag.rssi_dbm, diag.csi_len, diag.rate,
               diag.channel, diag.second_channel, diag.cur_bb_format,
               diag.cur_single_mpdu, diag.channel_estimate_valid,
               diag.channel_estimate_len, diag.rx_state);
        fflush(stdout);
        xSemaphoreGive(s_serial_mutex);
    }
}

static void print_meta(void)
{
    const receiver_counters_t counters = counters_snapshot();
    const uint64_t now_ms = boot_time_ms();
    const uint64_t interval_ms = now_ms - s_previous_meta_ms;
    const uint32_t mgmt_delta =
        counters.rx_from_tx_mgmt - s_previous_meta.rx_from_tx_mgmt;
    const uint32_t beacon_delta =
        counters.rx_from_tx_beacon - s_previous_meta.rx_from_tx_beacon;
    const uint32_t data_delta =
        counters.rx_from_tx_data - s_previous_meta.rx_from_tx_data;
    const uint32_t ctrl_delta =
        counters.rx_from_tx_ctrl - s_previous_meta.rx_from_tx_ctrl;
    const double interval_seconds = interval_ms > 0
                                        ? (double)interval_ms / 1000.0
                                        : 1.0;
    char tx_mac_text[18];
    char rx_mac_text[18];
    snprintf(tx_mac_text, sizeof(tx_mac_text), "%02x:%02x:%02x:%02x:%02x:%02x",
             s_tx_mac[0], s_tx_mac[1], s_tx_mac[2],
             s_tx_mac[3], s_tx_mac[4], s_tx_mac[5]);
    snprintf(rx_mac_text, sizeof(rx_mac_text), "%02x:%02x:%02x:%02x:%02x:%02x",
             s_rx_mac[0], s_rx_mac[1], s_rx_mac[2],
             s_rx_mac[3], s_rx_mac[4], s_rx_mac[5]);

    xSemaphoreTake(s_serial_mutex, portMAX_DELAY);
    printf("#META,boot_ms=%" PRIu64
           ",callbacks=%" PRIu32 ",mac_pass=%" PRIu32
           ",queued=%" PRIu32 ",dropped=%" PRIu32
           ",oversize=%" PRIu32 ",serial_sent=%" PRIu32
           ",csi_buffer_length=%u"
           ",meta_interval_ms=%" PRIu64
           ",rx_from_tx_mgmt_per_s=%.2f,rx_from_tx_beacon_per_s=%.2f"
           ",rx_from_tx_data_per_s=%.2f,rx_from_tx_ctrl_per_s=%.2f"
           ",rx_from_tx_mgmt_rate=%u,rx_from_tx_mgmt_bb_format=%u"
           ",rx_from_tx_data_rate=%u,rx_from_tx_data_bb_format=%u"
           ",rx_from_tx_ctrl_rate=%u,rx_from_tx_ctrl_bb_format=%u"
           ",csi_software_limit_bytes=%u,tx_chip=%s,rx_chip=%s"
           ",idf_version=%s,tx_mac=%s,rx_mac=%s,channel=%d"
           ",csi_config=enable:1;legacy:1;ht20:1;ht40:0;su:0;mu:0;dcm:0;beamformed:0;he_stbc:0;scale:0"
           ",csi_format=raw_signed_int8_bytes\n",
           now_ms, counters.callbacks, counters.mac_pass,
           counters.queued, counters.dropped, counters.oversize,
           counters.serial_sent,
           counters.max_csi_len, interval_ms,
           mgmt_delta / interval_seconds, beacon_delta / interval_seconds,
           data_delta / interval_seconds, ctrl_delta / interval_seconds,
           counters.rx_from_tx_mgmt_rate, counters.rx_from_tx_mgmt_format,
           counters.rx_from_tx_data_rate, counters.rx_from_tx_data_format,
           counters.rx_from_tx_ctrl_rate, counters.rx_from_tx_ctrl_format,
           CSI_SAMPLE_MAX_BYTES,
           WIFISENSE_TX_CHIP_TYPE, WIFISENSE_RX_CHIP_TYPE,
           esp_get_idf_version(), tx_mac_text, rx_mac_text,
           WIFISENSE_WIFI_CHANNEL);
    fflush(stdout);
    xSemaphoreGive(s_serial_mutex);
    s_previous_meta = counters;
    s_previous_meta_ms = now_ms;
}

static void serial_task(void *arg)
{
    (void)arg;
    uint32_t sample_number = 0;
    uint64_t next_meta_ms = boot_time_ms() + 1000;

    for (;;) {
        print_pending_csi_diagnostics();

        csi_sample_t *sample = NULL;
        if (xQueueReceive(s_csi_queue, &sample, pdMS_TO_TICKS(100)) == pdTRUE) {
            const uint32_t next_sample_number = sample_number + 1;
            if (write_sample(sample, next_sample_number)) {
                sample_number = next_sample_number;
                counter_increment(&s_counters.serial_sent);
            } else {
                counter_increment(&s_counters.dropped);
                print_event("serial_error", "reason=write_failed");
            }
            free(sample);
        }

        const uint64_t now_ms = boot_time_ms();
        if (now_ms >= next_meta_ms) {
            print_meta();
            next_meta_ms = now_ms + 1000;
        }
    }
}

void app_main(void)
{
    ESP_ERROR_CHECK(nvs_flash_init());

    s_csi_queue = xQueueCreate(CSI_QUEUE_DEPTH, sizeof(csi_sample_t *));
    s_serial_mutex = xSemaphoreCreateMutex();
    if (s_csi_queue == NULL || s_serial_mutex == NULL) {
        ESP_LOGE(TAG, "Failed to allocate CSI queue or serial mutex");
        return;
    }

    wifi_init_config_t wifi_init_config = WIFI_INIT_CONFIG_DEFAULT();
    ESP_ERROR_CHECK(esp_wifi_init(&wifi_init_config));
    ESP_ERROR_CHECK(esp_wifi_set_mode(WIFI_MODE_STA));
    ESP_ERROR_CHECK(esp_wifi_start());
    ESP_ERROR_CHECK(esp_wifi_set_ps(WIFI_PS_NONE));
    ESP_ERROR_CHECK(esp_wifi_set_channel(
        WIFISENSE_WIFI_CHANNEL, WIFI_SECOND_CHAN_NONE));
    ESP_ERROR_CHECK(esp_wifi_get_mac(WIFI_IF_STA, s_rx_mac));

    if (xTaskCreate(serial_task, "csi_serial", 12288, NULL, 6, NULL) != pdPASS) {
        ESP_LOGE(TAG, "Failed to create CSI serial task");
        return;
    }

    start_sniffer();
}
