/*
 * CATATAN: Sketsa ini TIDAK LAGI DIPAKAI karena peran anon tidak boleh menulis
 * ke tabel `public.deteksi` (hak INSERT dicabut pada skema Supabase terbaru).
 * Penulisan data saat ini hanya dilakukan lewat skrip laptop dengan secret key.
 *
 * WiFiSENSE — contoh uploader ESP32 (Arduino core for ESP32, arsip lama).
 *
 * Mengirim hasil deteksi ke tabel `deteksi` di Supabase setiap 3 detik.
 * Ganti isi perkirakanJumlahOrang() dengan output model CSI Anda.
 *
 * Isi konstanta di bawah. Anon key memang bersifat publik; akses dibatasi oleh
 * policy RLS di supabase/schema.sql.
 */
#include <WiFi.h>
#include <WiFiClientSecure.h>
#include <HTTPClient.h>

const char* WIFI_SSID         = "NAMA_WIFI";
const char* WIFI_PASSWORD     = "PASSWORD_WIFI";
const char* SUPABASE_URL      = "https://PROYEK-ANDA.supabase.co";
const char* SUPABASE_ANON_KEY = "ANON-KEY-ANDA";
const char* DEVICE_ID         = "esp32-room-01";

const unsigned long INTERVAL_KIRIM_MS = 3000;
unsigned long terakhirKirim = 0;

/** Tempat output model CSI (sementara diisi angka acak). */
void perkirakanJumlahOrang(int& jumlah, float& confidence) {
  jumlah = random(0, 4);                       // 0..3 orang
  confidence = 85.0 + random(0, 146) / 10.0;   // 85.0..99.5 %
}

void kirimDeteksi(int jumlah, float confidence, int rssi) {
  WiFiClientSecure client;
  client.setInsecure(); // hanya untuk demo; gunakan client.setCACert(...) untuk produksi
  HTTPClient http;
  http.begin(client, String(SUPABASE_URL) + "/rest/v1/deteksi");
  http.addHeader("apikey", SUPABASE_ANON_KEY);
  http.addHeader("Authorization", String("Bearer ") + SUPABASE_ANON_KEY);
  http.addHeader("Content-Type", "application/json");
  http.addHeader("Prefer", "return=minimal");

  String body = String("{\"jumlah_orang\":") + jumlah +
                ",\"confidence\":" + String(confidence, 1) +
                ",\"rssi\":" + rssi +
                ",\"device_id\":\"" + DEVICE_ID + "\"}";
  int kode = http.POST(body);
  if (kode < 200 || kode >= 300) {
    Serial.printf("Gagal kirim (%d): %s
", kode, http.getString().c_str());
  }
  http.end();
}

void setup() {
  Serial.begin(115200);
  WiFi.mode(WIFI_STA);
  WiFi.begin(WIFI_SSID, WIFI_PASSWORD);
  while (WiFi.status() != WL_CONNECTED) {
    delay(500);
    Serial.print('.');
  }
  Serial.printf("
Terhubung, IP %s
", WiFi.localIP().toString().c_str());
}

void loop() {
  if (WiFi.status() != WL_CONNECTED) {
    WiFi.reconnect();
    delay(1000);
    return;
  }
  if (millis() - terakhirKirim >= INTERVAL_KIRIM_MS) {
    terakhirKirim = millis();
    int jumlah;
    float confidence;
    perkirakanJumlahOrang(jumlah, confidence);
    kirimDeteksi(jumlah, confidence, WiFi.RSSI());
  }
}
