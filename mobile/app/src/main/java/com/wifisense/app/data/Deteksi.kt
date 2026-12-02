package com.wifisense.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.OffsetDateTime

/** Satu hasil deteksi dari ESP32 (satu baris tabel `deteksi`). */
data class Deteksi(
    val id: Long,
    val createdAt: Instant,
    val jumlahOrang: Int,
    val confidence: Double,
    val rssi: Int,
    val deviceId: String,
)

/** Bentuk JSON baris tabel `deteksi` seperti yang dikirim Supabase. */
@Serializable
data class DeteksiDto(
    val id: Long,
    @SerialName("created_at") val createdAt: String,
    @SerialName("jumlah_orang") val jumlahOrang: Int? = 0,
    val confidence: Double? = 0.0,
    val rssi: Int? = 0,
    @SerialName("device_id") val deviceId: String? = null,
) {
    /**
     * Mengubah DTO menjadi [Deteksi]. Nilai di luar rentang dirapikan agar UI tidak rusak.
     * Mengembalikan `null` jika waktu tidak bisa dibaca.
     */
    fun keModel(): Deteksi? {
        val waktu = runCatching { OffsetDateTime.parse(createdAt).toInstant() }.getOrNull() ?: return null
        return Deteksi(
            id = id,
            createdAt = waktu,
            jumlahOrang = (jumlahOrang ?: 0).coerceIn(0, Aturan.MAKS_ORANG),
            confidence = (confidence ?: 0.0).takeUnless { it.isNaN() }?.coerceIn(0.0, 100.0) ?: 0.0,
            rssi = rssi ?: 0,
            deviceId = deviceId.orEmpty().ifBlank { "-" },
        )
    }
}
