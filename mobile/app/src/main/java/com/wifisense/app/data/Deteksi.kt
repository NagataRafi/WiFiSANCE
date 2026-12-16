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
    val confidence: Double?,
    val rssi: Int?,
    val rateHz: Double?,
    val statusSinyal: StatusSinyal,
    val versiModel: String,
    val mode: ModeDeteksi,
    val deviceId: String,
    val profilAmp: List<Double>? = null,
    val profilVar: List<Double>? = null,
    val probJumlah: List<Double>? = null,
)

/** Bentuk JSON baris tabel `deteksi` seperti yang dikirim Supabase. */
@Serializable
data class DeteksiDto(
    val id: Long,
    @SerialName("created_at") val createdAt: String,
    val occupied: Boolean? = null,
    @SerialName("jumlah_orang") val jumlahOrang: Int? = null,
    val confidence: Double? = null,
    val rssi: Int? = null,
    @SerialName("rate_hz") val rateHz: Double? = null,
    @SerialName("signal_status") val signalStatus: String? = null,
    @SerialName("model_version") val modelVersion: String? = null,
    val mode: String? = null,
    @SerialName("device_id") val deviceId: String? = null,
    @SerialName("profil_amp") val profilAmp: List<Double>? = null,
    @SerialName("profil_var") val profilVar: List<Double>? = null,
    @SerialName("prob_jumlah") val probJumlah: List<Double>? = null,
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
            confidence = confidence?.takeIf { it.isFinite() }?.coerceIn(0.0, 100.0),
            rssi = rssi,
            rateHz = rateHz?.takeUnless { !it.isFinite() || it < 0.0 },
            statusSinyal = parseStatusSinyal(signalStatus),
            versiModel = modelVersion.orEmpty().ifBlank { "-" },
            mode = parseMode(mode),
            deviceId = deviceId.orEmpty().ifBlank { "-" },
            profilAmp = validasiProfil(profilAmp),
            profilVar = validasiProfil(profilVar),
            probJumlah = validasiProbJumlah(probJumlah),
        )
    }

    companion object {
        const val PANJANG_PROFIL = 56
        const val PANJANG_PROB_JUMLAH = 4

        private fun validasiProfil(nilai: List<Double>?): List<Double>? {
            if (nilai == null || nilai.size != PANJANG_PROFIL) return null
            if (nilai.any { !it.isFinite() }) return null
            return nilai.toList()
        }

        private fun validasiProbJumlah(nilai: List<Double>?): List<Double>? {
            if (nilai == null || nilai.size != PANJANG_PROB_JUMLAH) return null
            if (nilai.any { !it.isFinite() || it < 0.0 || it > 1.0 }) return null
            return nilai.toList()
        }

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
