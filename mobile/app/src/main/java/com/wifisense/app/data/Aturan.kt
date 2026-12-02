package com.wifisense.app.data

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** Aturan bisnis WiFiSENSE dalam bentuk fungsi murni agar mudah diuji. */
object Aturan {

    /** Jumlah orang maksimum yang bisa dideteksi model. */
    const val MAKS_ORANG = 3

    /** ESP32 dianggap Online jika data terakhir masuk kurang dari batas ini. */
    val BATAS_ONLINE: Duration = Duration.ofSeconds(30)

    private val BULAN = listOf("Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des")

    /** Ruangan Terisi jika ada minimal satu orang. */
    fun ruanganTerisi(jumlahOrang: Int): Boolean = jumlahOrang > 0

    /** Teks singkat status ruangan: "Terisi" atau "Kosong". */
    fun statusRuangan(jumlahOrang: Int): String = if (ruanganTerisi(jumlahOrang)) "Terisi" else "Kosong"

    /** `true` jika data terakhir diterima kurang dari 30 detik sebelum [sekarang]. */
    fun esp32Online(waktuTerakhir: Instant?, sekarang: Instant): Boolean =
        waktuTerakhir != null && Duration.between(waktuTerakhir, sekarang) < BATAS_ONLINE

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
