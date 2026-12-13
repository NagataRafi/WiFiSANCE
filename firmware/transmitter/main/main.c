#include <inttypes.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>

#include "esp_event.h"
#include "esp_log.h"
#include "esp_netif.h"
#include "esp_timer.h"
#include "esp_wifi.h"
#include "nvs_flash.h"

#include "freertos/FreeRTOS.h"
#include "freertos/task.h"

#include "wifisense_config.h"

#define TX_PERIOD_MS 20
#define IEEE80211_HEADER_SIZE 24
#define LLC_SNAP_SIZE 8
#define APP_PAYLOAD_SIZE 8
#define RAW_FRAME_SIZE (IEEE80211_HEADER_SIZE + LLC_SNAP_SIZE + APP_PAYLOAD_SIZE)

static const char *TAG = "wifisense_tx";

static uint64_t boot_time_ms(void)
{
    return (uint64_t)(esp_timer_get_time() / 1000);
}

static void log_station_connect(const uint8_t mac[6], unsigned int aid)
{
    printf("#EVENT,timestamp_ms=%llu,type=station_connect,mac=%02x:%02x:%02x:%02x:%02x:%02x,reason=association_success,aid=%u\n",
           (unsigned long long)boot_time_ms(), mac[0], mac[1], mac[2],
           mac[3], mac[4], mac[5], aid);
}

static void log_station_disconnect(const uint8_t mac[6], unsigned int reason)
{
    printf("#EVENT,timestamp_ms=%llu,type=station_disconnect,mac=%02x:%02x:%02x:%02x:%02x:%02x,reason=%u\n",
           (unsigned long long)boot_time_ms(), mac[0], mac[1], mac[2],
           mac[3], mac[4], mac[5], reason);
}

static void wifi_event_handler(void *arg, esp_event_base_t event_base,
                               int32_t event_id, void *event_data)
{
    (void)arg;

    if (event_base != WIFI_EVENT) {
        return;
    }

    if (event_id == WIFI_EVENT_AP_STACONNECTED) {
        const wifi_event_ap_staconnected_t *event =
            (const wifi_event_ap_staconnected_t *)event_data;
        log_station_connect(event->mac, event->aid);
    } else if (event_id == WIFI_EVENT_AP_STADISCONNECTED) {
        const wifi_event_ap_stadisconnected_t *event =
            (const wifi_event_ap_stadisconnected_t *)event_data;
        log_station_disconnect(event->mac, event->reason);
    }
}

static void raw_frame_sender_task(void *arg)
{
    (void)arg;
    uint8_t ap_mac[6];
    ESP_ERROR_CHECK(esp_wifi_get_mac(WIFI_IF_AP, ap_mac));

    uint8_t frame[RAW_FRAME_SIZE] = {0};
    frame[0] = 0x08;
    /* Non-QoS data frame from AP: ToDS=0, FromDS=1. */
    frame[1] = 0x02;
    memset(&frame[4], 0xff, 6);
    memcpy(&frame[10], ap_mac, sizeof(ap_mac));
    memcpy(&frame[16], ap_mac, sizeof(ap_mac));
    const uint8_t llc_snap[LLC_SNAP_SIZE] = {
        0xaa, 0xaa, 0x03, 0x00, 0x00, 0x00, 0x88, 0xb5,
    };
    memcpy(&frame[IEEE80211_HEADER_SIZE], llc_snap, sizeof(llc_snap));
    memcpy(&frame[IEEE80211_HEADER_SIZE + LLC_SNAP_SIZE], "WSCS", 4);

    TickType_t last_wake = xTaskGetTickCount();
    uint32_t sequence = 0;
    uint64_t sent = 0;
    uint64_t failed = 0;
    uint64_t report_start_us = (uint64_t)esp_timer_get_time();
    esp_err_t last_result = ESP_OK;

    for (;;) {
        const uint32_t current_sequence = sequence++;
        const size_t sequence_offset = IEEE80211_HEADER_SIZE + LLC_SNAP_SIZE + 4;
        frame[sequence_offset] = (uint8_t)(current_sequence >> 24);
        frame[sequence_offset + 1] = (uint8_t)(current_sequence >> 16);
        frame[sequence_offset + 2] = (uint8_t)(current_sequence >> 8);
        frame[sequence_offset + 3] = (uint8_t)current_sequence;

        last_result = esp_wifi_80211_tx(
            WIFI_IF_AP, frame, sizeof(frame), true);
        if (last_result == ESP_OK) {
            sent++;
        } else {
            failed++;
        }

        vTaskDelayUntil(&last_wake, pdMS_TO_TICKS(TX_PERIOD_MS));

        const uint64_t now_us = (uint64_t)esp_timer_get_time();
        const uint64_t elapsed_us = now_us - report_start_us;
        if (elapsed_us >= 10000000) {
            const double elapsed_seconds = (double)elapsed_us / 1000000.0;
            ESP_LOGI(TAG,
                     "10s raw_tx: sent=%" PRIu64 " failed=%" PRIu64
                     " sent_per_s=%.2f failed_per_s=%.2f last_ret=%s(0x%x)",
                     sent, failed, (double)sent / elapsed_seconds,
                     (double)failed / elapsed_seconds,
                     esp_err_to_name(last_result), (unsigned)last_result);
            sent = 0;
            failed = 0;
            report_start_us = now_us;
        }
    }
}

void app_main(void)
{
    ESP_ERROR_CHECK(nvs_flash_init());
    ESP_ERROR_CHECK(esp_netif_init());
    ESP_ERROR_CHECK(esp_event_loop_create_default());
    (void)esp_netif_create_default_wifi_ap();

    wifi_init_config_t wifi_init_config = WIFI_INIT_CONFIG_DEFAULT();
    ESP_ERROR_CHECK(esp_wifi_init(&wifi_init_config));
    ESP_ERROR_CHECK(esp_event_handler_register(WIFI_EVENT, ESP_EVENT_ANY_ID,
                                                wifi_event_handler, NULL));

    wifi_config_t ap_config = {
        .ap = {
            .ssid = WIFISENSE_WIFI_SSID,
            .password = WIFISENSE_WIFI_PASSWORD,
            .ssid_len = 0,
            .channel = WIFISENSE_WIFI_CHANNEL,
            .authmode = WIFI_AUTH_WPA2_PSK,
            .max_connection = 1,
            .beacon_interval = 100,
        },
    };

    ESP_ERROR_CHECK(esp_wifi_set_mode(WIFI_MODE_AP));
    ESP_ERROR_CHECK(esp_wifi_set_config(WIFI_IF_AP, &ap_config));
    ESP_ERROR_CHECK(esp_wifi_set_protocol(
        WIFI_IF_AP, WIFI_PROTOCOL_11B | WIFI_PROTOCOL_11G | WIFI_PROTOCOL_11N));
    ESP_ERROR_CHECK(esp_wifi_config_80211_tx_rate(
        WIFI_IF_AP, WIFI_PHY_RATE_6M));
    ESP_ERROR_CHECK(esp_wifi_start());
    ESP_ERROR_CHECK(esp_wifi_set_bandwidth(WIFI_IF_AP, WIFI_BW20));
    ESP_ERROR_CHECK(esp_wifi_set_ps(WIFI_PS_NONE));

    uint8_t ap_mac[6];
    uint8_t primary_channel = 0;
    wifi_second_chan_t secondary_channel = WIFI_SECOND_CHAN_NONE;
    ESP_ERROR_CHECK(esp_wifi_get_mac(WIFI_IF_AP, ap_mac));
    ESP_ERROR_CHECK(esp_wifi_get_channel(&primary_channel, &secondary_channel));
    printf("#EVENT,timestamp_ms=%llu,type=ap_ready,ssid=%s,channel=%u,ap_mac=%02x:%02x:%02x:%02x:%02x:%02x\n",
           (unsigned long long)boot_time_ms(), WIFISENSE_WIFI_SSID,
           primary_channel, ap_mac[0], ap_mac[1], ap_mac[2],
           ap_mac[3], ap_mac[4], ap_mac[5]);
    fflush(stdout);
    if (primary_channel != WIFISENSE_WIFI_CHANNEL) {
        ESP_LOGE(TAG, "Unexpected AP channel: expected=%d actual=%u",
                 WIFISENSE_WIFI_CHANNEL, primary_channel);
        return;
    }

    ESP_LOGI(TAG,
             "SoftAP ready: ssid=%s channel=%d bandwidth=HT20 tx_rate=6Mbps",
             WIFISENSE_WIFI_SSID, WIFISENSE_WIFI_CHANNEL);
    if (xTaskCreate(raw_frame_sender_task, "raw_frame_sender", 4096,
                    NULL, 5, NULL) != pdPASS) {
        ESP_LOGE(TAG, "Failed to create raw frame sender task");
    }
}
