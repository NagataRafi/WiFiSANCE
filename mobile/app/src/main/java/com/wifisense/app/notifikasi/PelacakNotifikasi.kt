package com.wifisense.app.notifikasi

import com.wifisense.app.data.Deteksi
import com.wifisense.app.data.ModeDeteksi
import com.wifisense.app.data.StatusKoneksiDatabase
import java.time.Duration
import java.time.Instant

/**
 * Mengatur pemicu notifikasi koneksi Realtime dan transisi hunian ruangan dengan
 * proteksi anti-spam (sekali per sesi koneksi + cooldown 15 detik antar notifikasi hunian).
 */
class PelacakNotifikasi(
    private val pengirim: NotifikasiDeteksi?,
    private val notifikasiAktif: () -> Boolean = { true },
    private val modeDemo: () -> Boolean = { false },
    private val jam: () -> Instant = Instant::now,
    private val cooldownMs: Long = COOLDOWN_HUNIAN_MS,
) {
    private var realtimeAktif = false
    private var sudahNotifTersambung = false
    private var statusTerisiSebelumnya: Boolean? = null
    private var waktuNotifHunianTerakhir: Instant? = null

    /** Menandai status awal dari pemuatan riwayat awal tanpa memicu notifikasi apa pun. */
    fun catatRiwayatAwal(terbaru: Deteksi?) {
        realtimeAktif = false
        statusTerisiSebelumnya = terbaru?.terisi
    }

    /** Menandai bahwa aliran Realtime mulai didengarkan dan mengevaluasi status koneksi saat ini. */
    fun mulaiRealtime(statusKoneksi: StatusKoneksiDatabase) {
        realtimeAktif = true
        perbaruiStatusKoneksi(statusKoneksi)
    }

    /** Menandai aliran Realtime berhenti sementara tanpa memicu notifikasi. */
    fun hentikanRealtime() {
        realtimeAktif = false
    }

    /**
     * Memeriksa perubahan status koneksi Realtime.
     * Notifikasi tersambung dikirim sekali per sesi koneksi dan diulang hanya jika
     * koneksi sempat [StatusKoneksiDatabase.TERPUTUS] lalu tersambung kembali.
     */
    fun perbaruiStatusKoneksi(statusKoneksi: StatusKoneksiDatabase) {
        if (statusKoneksi == StatusKoneksiDatabase.TERPUTUS) {
            sudahNotifTersambung = false
            return
        }
        if (
            realtimeAktif &&
            statusKoneksi == StatusKoneksiDatabase.TERHUBUNG &&
            !sudahNotifTersambung &&
            !modeDemo() &&
            notifikasiAktif()
        ) {
            pengirim?.tampilkanTersambung()
            sudahNotifTersambung = true
        }
    }

    /**
     * Mengevaluasi satu pembaruan [Deteksi] yang baru datang dari aliran Realtime.
     * Hanya memicu notifikasi jika bertransisi dari kosong/tidak diketahui (`null` / `false`)
     * menjadi terisi (`true`), bukan mode Demo/Sintetis, dan jeda >= [cooldownMs].
     */
    fun prosesDeteksiRealtime(baru: Deteksi) {
        val terisiSebelumnya = statusTerisiSebelumnya
        statusTerisiSebelumnya = baru.terisi

        if (!realtimeAktif || modeDemo() || baru.mode == ModeDeteksi.SINTETIS || !notifikasiAktif()) {
            return
        }
        val transisiKeTerisi = (terisiSebelumnya != true) && baru.terisi
        if (!transisiKeTerisi) return

        val sekarang = jam()
        val terakhir = waktuNotifHunianTerakhir
        val sudahLewatCooldown =
            terakhir == null || Duration.between(terakhir, sekarang).toMillis() >= cooldownMs
        if (sudahLewatCooldown) {
            pengirim?.tampilkanRuanganTerisi()
            waktuNotifHunianTerakhir = sekarang
        }
    }

    companion object {
        const val COOLDOWN_HUNIAN_MS = 15_000L
    }
}
