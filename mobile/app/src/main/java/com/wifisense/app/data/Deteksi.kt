package com.wifisense.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Locale

enum class StatusSinyal {
    OK,
    GAP,
    OFFLINE,
    TIDAK_DIKETAHUI,
}

enum class ModeDeteksi {
    REPLAY,
    LIVE,
    SINTETIS,
    TIDAK_DIKETAHUI,
}

/** Satu hasil deteksi dari tabel `public.deteksi` di Supabase. */
data class Deteksi(
    val id: Long,
    val createdAt: Instant,
    val terisi: Boolean,
    val jumlahOrang: Int?,
    val confidence: Double,
    val rssi: Int?,
    val rateHz: Double?,
    val statusSinyal: StatusSinyal,
    val versiModel: String,
    val mode: ModeDeteksi,
    val deviceId: String,
)

/** Bentuk JSON baris tabel `deteksi` seperti yang dikirim Supabase. */
@Serializable
data class DeteksiDto(
    val id: Long,
    @SerialName("created_at") val createdAt: String,
    val occupied: Boolean? = null,
    @SerialName("jumlah_orang") val jumlahOrang: Int? = null,
    val confidence: Double? = 0.0,
    val rssi: Int? = null,
    @SerialName("rate_hz") val rateHz: Double? = null,
    @SerialName("signal_status") val signalStatus: String? = null,
    @SerialName("model_version") val modelVersion: String? = null,
    val mode: String? = null,
    @SerialName("device_id") val deviceId: String? = null,
) {
    /**
     * Mengubah DTO menjadi [Deteksi]. Nilai di luar rentang dirapikan agar UI tidak rusak.
     * Mengembalikan `null` jika waktu tidak bisa dibaca atau `occupied` bernilai `null`.
     */
    fun keModel(): Deteksi? {
        val waktu = runCatching { OffsetDateTime.parse(createdAt).toInstant() }.getOrNull() ?: return null
        val terisiValid = occupied ?: return null
        return Deteksi(
            id = id,
            createdAt = waktu,
            terisi = terisiValid,
            jumlahOrang = jumlahOrang?.coerceAtLeast(0),
            confidence = (confidence ?: 0.0).takeUnless { it.isNaN() }?.coerceIn(0.0, 100.0) ?: 0.0,
            rssi = rssi,
            rateHz = rateHz?.takeUnless { it.isNaN() || it < 0.0 },
            statusSinyal = parseStatusSinyal(signalStatus),
            versiModel = modelVersion.orEmpty().ifBlank { "-" },
            mode = parseMode(mode),
            deviceId = deviceId.orEmpty().ifBlank { "-" },
        )
    }

    private companion object {
        fun parseStatusSinyal(nilai: String?): StatusSinyal = when (nilai?.trim()?.lowercase(Locale.ROOT)) {
            "ok" -> StatusSinyal.OK
            "gap" -> StatusSinyal.GAP
            "offline" -> StatusSinyal.OFFLINE
            else -> StatusSinyal.TIDAK_DIKETAHUI
        }

        fun parseMode(nilai: String?): ModeDeteksi = when (nilai?.trim()?.lowercase(Locale.ROOT)) {
            "replay" -> ModeDeteksi.REPLAY
            "live" -> ModeDeteksi.LIVE
            "synthetic" -> ModeDeteksi.SINTETIS
            else -> ModeDeteksi.TIDAK_DIKETAHUI
        }
    }
}
