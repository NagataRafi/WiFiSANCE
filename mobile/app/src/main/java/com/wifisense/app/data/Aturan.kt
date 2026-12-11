package com.wifisense.app.data

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** Status tampilan perangkat/prediksi pada Beranda. */
enum class StatusTampilan {
    LIVE,
    DIJEDA,
    OFFLINE,
}

/** Aturan bisnis WiFiSENSE dalam bentuk fungsi murni agar mudah diuji. */
object Aturan {

    /** Jumlah orang maksimum yang bisa dideteksi model. */
    const val MAKS_ORANG = 3

    /** Perangkat dianggap Online jika data terakhir masuk kurang dari batas ini. */
    val BATAS_ONLINE: Duration = Duration.ofSeconds(10)

    private val BULAN = listOf("Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des")

    /** Teks singkat status ruangan dari kolom `occupied`: "Terisi" atau "Kosong". */
    fun statusRuangan(terisi: Boolean): String = if (terisi) "Terisi" else "Kosong"

    /** Teks hunian: angka jika [jumlahOrang] tersedia, atau "Ada orang"/"Kosong" dari [terisi] jika null. */
    fun teksHunian(jumlahOrang: Int?, terisi: Boolean): String = when {
        jumlahOrang != null -> "$jumlahOrang Orang"
        terisi -> "Ada orang"
        else -> "Kosong"
    }

    /** `true` jika data terakhir diterima kurang dari 10 detik sebelum [sekarang]. */
    fun esp32Online(waktuTerakhir: Instant?, sekarang: Instant): Boolean =
        waktuTerakhir != null && Duration.between(waktuTerakhir, sekarang) < BATAS_ONLINE

    /** Status tampilan berdasarkan status online (< 10 detik) dan [StatusSinyal]. */
    fun statusTampilan(online: Boolean, statusSinyal: StatusSinyal?): StatusTampilan {
        if (!online) return StatusTampilan.OFFLINE
        return when (statusSinyal) {
            StatusSinyal.OK -> StatusTampilan.LIVE
            StatusSinyal.GAP -> StatusTampilan.DIJEDA
            StatusSinyal.OFFLINE, StatusSinyal.TIDAK_DIKETAHUI, null -> StatusTampilan.OFFLINE
        }
    }

    /** Label chip sumber data untuk [ModeDeteksi]. */
    fun labelMode(mode: ModeDeteksi): String = when (mode) {
        ModeDeteksi.REPLAY -> "Data uji (replay)"
        ModeDeteksi.SINTETIS -> "Data sintetis"
        ModeDeteksi.LIVE -> "Live"
        ModeDeteksi.TIDAK_DIKETAHUI -> "Mode tidak diketahui"
    }

    /** Format laju data dalam Hz (satu desimal), atau "-" jika null. */
    fun formatRateHz(rateHz: Double?): String =
        rateHz?.let { String.format(Locale.ROOT, "%.1f Hz", it) } ?: "-"

    /** Format waktu seperti "01 Des 2026 • 09:35" pada zona [zona]. */
    fun formatWaktu(waktu: Instant, zona: ZoneId = ZoneId.systemDefault()): String {
        val w = waktu.atZone(zona)
        return String.format(
            Locale.ROOT,
            "%02d %s %d • %02d:%02d",
            w.dayOfMonth, BULAN[w.monthValue - 1], w.year, w.hour, w.minute,
        )
    }

    /** Format tanggal seperti "01 Des 2026". */
    fun formatTanggal(tanggal: LocalDate): String =
        String.format(Locale.ROOT, "%02d %s %d", tanggal.dayOfMonth, BULAN[tanggal.monthValue - 1], tanggal.year)

    /** Rentang waktu satu hari penuh: awal hari (termasuk) sampai awal hari berikutnya (tidak termasuk). */
    fun rentangHari(tanggal: LocalDate, zona: ZoneId): Pair<Instant, Instant> =
        tanggal.atStartOfDay(zona).toInstant() to tanggal.plusDays(1).atStartOfDay(zona).toInstant()

    /**
     * Menyaring [data] untuk [tanggal] tertentu (`null` = semua tanggal),
     * lalu mengurutkan dari yang terbaru.
     */
    fun saringPerTanggal(data: List<Deteksi>, tanggal: LocalDate?, zona: ZoneId): List<Deteksi> {
        val hasil = if (tanggal == null) {
            data
        } else {
            val (awal, akhir) = rentangHari(tanggal, zona)
            data.filter { !it.createdAt.isBefore(awal) && it.createdAt.isBefore(akhir) }
        }
        return hasil.sortedByDescending { it.createdAt }
    }
}
