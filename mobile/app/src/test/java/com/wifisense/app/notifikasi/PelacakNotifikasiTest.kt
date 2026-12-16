package com.wifisense.app.notifikasi

import com.wifisense.app.data.ModeDeteksi
import com.wifisense.app.data.StatusKoneksiDatabase
import com.wifisense.app.deteksi
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class PelacakNotifikasiTest {

    private class PengirimPalsu : NotifikasiDeteksi {
        var jumlahTersambung = 0
        var jumlahRuanganTerisi = 0

        override fun tampilkanTersambung() {
            jumlahTersambung++
        }

        override fun tampilkanRuanganTerisi() {
            jumlahRuanganTerisi++
        }
    }

    @Test
    fun riwayatAwal_tidakMemicuNotifikasi() {
        val pengirim = PengirimPalsu()
        val pelacak = PelacakNotifikasi(pengirim)

        pelacak.catatRiwayatAwal(deteksi(1, "2026-12-16T12:00:00Z", jumlah = null, terisi = true))
        pelacak.perbaruiStatusKoneksi(StatusKoneksiDatabase.TERHUBUNG)

        assertEquals(0, pengirim.jumlahTersambung)
        assertEquals(0, pengirim.jumlahRuanganTerisi)
    }

    @Test
    fun notifikasiTersambung_hanyaSekaliPerSesiKoneksi() {
        val pengirim = PengirimPalsu()
        val pelacak = PelacakNotifikasi(pengirim)

        pelacak.catatRiwayatAwal(null)
        pelacak.mulaiRealtime(StatusKoneksiDatabase.MENGHUBUNGKAN)
        assertEquals(0, pengirim.jumlahTersambung)

        pelacak.perbaruiStatusKoneksi(StatusKoneksiDatabase.TERHUBUNG)
        pelacak.perbaruiStatusKoneksi(StatusKoneksiDatabase.TERHUBUNG)
        assertEquals(1, pengirim.jumlahTersambung)

        // Putus lalu tersambung ulang -> sesi koneksi baru memicu sekali lagi
        pelacak.perbaruiStatusKoneksi(StatusKoneksiDatabase.TERPUTUS)
        pelacak.perbaruiStatusKoneksi(StatusKoneksiDatabase.TERHUBUNG)
        assertEquals(2, pengirim.jumlahTersambung)
    }

    @Test
    fun transisiHunian_danCooldown15DetikMencegahSpam() {
        val pengirim = PengirimPalsu()
        var sekarang = Instant.parse("2026-12-16T12:00:00Z")
        val pelacak = PelacakNotifikasi(pengirim, jam = { sekarang })

        // Riwayat awal kosong (false)
        pelacak.catatRiwayatAwal(deteksi(1, "2026-12-16T11:59:58Z", jumlah = null, terisi = false))
        pelacak.mulaiRealtime(StatusKoneksiDatabase.TERHUBUNG)

        // Tetap kosong -> tidak memicu
        pelacak.prosesDeteksiRealtime(deteksi(2, "2026-12-16T12:00:00Z", jumlah = null, terisi = false))
        assertEquals(0, pengirim.jumlahRuanganTerisi)

        // Transisi false -> true pada t=0s -> memicu #1
        pelacak.prosesDeteksiRealtime(deteksi(3, "2026-12-16T12:00:02Z", jumlah = null, terisi = true))
        assertEquals(1, pengirim.jumlahRuanganTerisi)

        // Tetap true pada t=20s -> tidak memicu (bukan transisi)
        sekarang = sekarang.plusSeconds(20)
        pelacak.prosesDeteksiRealtime(deteksi(4, "2026-12-16T12:00:20Z", jumlah = null, terisi = true))
        assertEquals(1, pengirim.jumlahRuanganTerisi)

        // Transisi true -> false lalu kembali false -> true dalam < 15 detik (t=25s dan t=30s) -> ditahan cooldown
        sekarang = sekarang.plusSeconds(5)
        pelacak.prosesDeteksiRealtime(deteksi(5, "2026-12-16T12:00:25Z", jumlah = null, terisi = false))
        sekarang = sekarang.plusSeconds(5)
        pelacak.prosesDeteksiRealtime(deteksi(6, "2026-12-16T12:00:30Z", jumlah = null, terisi = true))
        // Jeda sejak notif #1 (t=0s) baru 30s? Perhatian: t=0s -> +20s -> +5s -> +5s = 30s >= 15s!
        assertEquals(2, pengirim.jumlahRuanganTerisi)

        // Uji fluktuasi cepat < 15 detik setelah notif #2 (pada t=30s):
        sekarang = sekarang.plusSeconds(4) // t=34s
        pelacak.prosesDeteksiRealtime(deteksi(7, "2026-12-16T12:00:34Z", jumlah = null, terisi = false))
        sekarang = sekarang.plusSeconds(5) // t=39s (selisih 9s < 15s) -> ditahan cooldown
        pelacak.prosesDeteksiRealtime(deteksi(8, "2026-12-16T12:00:39Z", jumlah = null, terisi = true))
        assertEquals(2, pengirim.jumlahRuanganTerisi)

        // Fluktuasi berikutnya setelah melewati 15s sejak notif #2 (t=46s >= 30+15) -> memicu #3
        sekarang = sekarang.plusSeconds(3) // t=42s
        pelacak.prosesDeteksiRealtime(deteksi(9, "2026-12-16T12:00:42Z", jumlah = null, terisi = false))
        sekarang = sekarang.plusSeconds(4) // t=46s
        pelacak.prosesDeteksiRealtime(deteksi(10, "2026-12-16T12:00:46Z", jumlah = null, terisi = true))
        assertEquals(3, pengirim.jumlahRuanganTerisi)
    }

    @Test
    fun modeDemoSintetisDanToggleNonaktif_tidakMemicuNotifikasi() {
        val pengirim = PengirimPalsu()
        var demo = true
        var aktif = true
        val pelacak = PelacakNotifikasi(
            pengirim = pengirim,
            notifikasiAktif = { aktif },
            modeDemo = { demo },
        )

        pelacak.catatRiwayatAwal(deteksi(1, "2026-12-16T12:00:00Z", jumlah = null, terisi = false))
        pelacak.mulaiRealtime(StatusKoneksiDatabase.TERHUBUNG)
        pelacak.prosesDeteksiRealtime(deteksi(2, "2026-12-16T12:00:03Z", jumlah = null, terisi = true))
        assertEquals(0, pengirim.jumlahTersambung)
        assertEquals(0, pengirim.jumlahRuanganTerisi)

        // Matikan demo, matikan toggle -> tetap 0
        demo = false
        aktif = false
        pelacak.prosesDeteksiRealtime(deteksi(3, "2026-12-16T12:00:06Z", jumlah = null, terisi = false))
        pelacak.prosesDeteksiRealtime(deteksi(4, "2026-12-16T12:00:09Z", jumlah = null, terisi = true))
        assertEquals(0, pengirim.jumlahTersambung)
        assertEquals(0, pengirim.jumlahRuanganTerisi)

        // Aktifkan toggle, data SINTETIS tetap tidak memicu notifikasi hunian
        aktif = true
        pelacak.prosesDeteksiRealtime(deteksi(5, "2026-12-16T12:00:12Z", jumlah = null, terisi = false, mode = ModeDeteksi.SINTETIS))
        pelacak.prosesDeteksiRealtime(deteksi(6, "2026-12-16T12:00:15Z", jumlah = null, terisi = true, mode = ModeDeteksi.SINTETIS))
        assertEquals(0, pengirim.jumlahRuanganTerisi)
    }
}
