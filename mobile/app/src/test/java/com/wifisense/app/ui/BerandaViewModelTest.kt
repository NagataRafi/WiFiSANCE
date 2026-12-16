package com.wifisense.app.ui

import androidx.lifecycle.viewModelScope
import com.wifisense.app.AturanDispatcherMain
import com.wifisense.app.RepositoryPalsu
import com.wifisense.app.data.StatusKoneksiDatabase
import com.wifisense.app.data.StatusSinyal
import com.wifisense.app.data.StatusTampilan
import com.wifisense.app.deteksi
import com.wifisense.app.notifikasi.NotifikasiDeteksi
import com.wifisense.app.notifikasi.PreferensiNotifikasiMemori
import com.wifisense.app.ui.beranda.BerandaViewModel
import com.wifisense.app.ui.beranda.ModeGrafik
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class BerandaViewModelTest {

    @get:Rule
    val main = AturanDispatcherMain()

    private var sekarang = Instant.parse("2026-12-01T02:35:05Z")

    private val dibuat = mutableListOf<BerandaViewModel>()

    private fun buatViewModel(repo: RepositoryPalsu) = BerandaViewModel(repo, jam = { sekarang }).also { dibuat += it }

    /**
     * BerandaViewModel punya loop cek Online yang tidak pernah selesai, jadi scope-nya
     * dibatalkan di akhir test agar runTest tidak menunggu selamanya.
     */
    private fun tes(blok: suspend TestScope.() -> Unit) = runTest(main.dispatcher) {
        try {
            blok()
        } finally {
            dibuat.forEach { it.viewModelScope.cancel() }
        }
    }

    @Test
    fun dataKosong_menampilkanKosongDanOffline() = tes {
        val vm = buatViewModel(RepositoryPalsu())
        assertEquals(UiState.Memuat, vm.state.value.konten)
        runCurrent()
        assertEquals(UiState.Kosong, vm.state.value.konten)
        assertFalse(vm.state.value.online)
        assertEquals(StatusTampilan.OFFLINE, vm.state.value.statusTampilan)
    }

    @Test
    fun dataAda_menampilkanTerbaruDanGrafik7DataUrutWaktu() = tes {
        val data = (1..9).map { deteksi(it.toLong(), "2026-12-01T02:35:0${it}Z", jumlah = it % 4) }
        sekarang = Instant.parse("2026-12-01T02:35:10Z")
        val vm = buatViewModel(RepositoryPalsu(data.shuffled()))
        runCurrent()
        val konten = vm.state.value.konten as UiState.Berhasil
        assertEquals(9L, konten.data.terbaru.id)
        assertEquals((3..9).map { it % 4 }, konten.data.grafik)
        assertEquals(ModeGrafik.JUMLAH_ORANG, konten.data.modeGrafik)
        assertTrue(vm.state.value.online)
        assertEquals(StatusTampilan.LIVE, vm.state.value.statusTampilan)
    }

    @Test
    fun jumlahOrangNull_menghasilkanTeksHunianDanGrafikStatusRuangan() = tes {
        val data = listOf(
            deteksi(1, "2026-12-01T02:35:00Z", jumlah = 2, terisi = true),
            deteksi(2, "2026-12-01T02:35:02Z", jumlah = null, terisi = false),
            deteksi(3, "2026-12-01T02:35:04Z", jumlah = null, terisi = true),
        )
        val vm = buatViewModel(RepositoryPalsu(data))
        runCurrent()
        val konten = vm.state.value.konten as UiState.Berhasil
        assertNull(konten.data.terbaru.jumlahOrang)
        assertEquals("Ada orang", konten.data.teksHunian)
        assertEquals(ModeGrafik.STATUS_RUANGAN, konten.data.modeGrafik)
        assertEquals(listOf(1, 0, 1), konten.data.grafik)
    }

    @Test
    fun jumlahOrangNullDanTerisiFalse_menghasilkanTeksKosong() = tes {
        val vm = buatViewModel(
            RepositoryPalsu(
                listOf(deteksi(1, "2026-12-01T02:35:04Z", jumlah = null, terisi = false)),
            ),
        )
        runCurrent()
        val konten = vm.state.value.konten as UiState.Berhasil
        assertEquals("Kosong", konten.data.teksHunian)
        assertEquals(ModeGrafik.STATUS_RUANGAN, konten.data.modeGrafik)
        assertEquals(listOf(0), konten.data.grafik)
    }

    @Test
    fun dataRealtime_memperbaruiTampilan() = tes {
        val repo = RepositoryPalsu(listOf(deteksi(1, "2026-12-01T02:35:00Z", jumlah = 0)))
        val vm = buatViewModel(repo)
        runCurrent()
        repo.aliran.emit(deteksi(2, "2026-12-01T02:35:03Z", jumlah = 3, rssi = -70))
        runCurrent()
        val konten = vm.state.value.konten as UiState.Berhasil
        assertEquals(3, konten.data.terbaru.jumlahOrang)
        assertEquals(-70, konten.data.terbaru.rssi!!)
        assertEquals(listOf(0, 3), konten.data.grafik)
    }

    @Test
    fun statusOnlineBerubahOfflineSetelah10Detik() = tes {
        val vm = buatViewModel(RepositoryPalsu(listOf(deteksi(1, "2026-12-01T02:35:00Z"))))
        runCurrent()
        assertTrue(vm.state.value.online)
        assertEquals(StatusTampilan.LIVE, vm.state.value.statusTampilan)

        sekarang = Instant.parse("2026-12-01T02:35:10Z")
        advanceTimeBy(1_001)
        assertFalse(vm.state.value.online)
        assertEquals(StatusTampilan.OFFLINE, vm.state.value.statusTampilan)
    }

    @Test
    fun statusSinyalGap_menjadiDijedaSaatOnline() = tes {
        val vm = buatViewModel(
            RepositoryPalsu(
                listOf(deteksi(1, "2026-12-01T02:35:00Z", statusSinyal = StatusSinyal.GAP)),
            ),
        )
        runCurrent()
        assertTrue(vm.state.value.online)
        assertEquals(StatusTampilan.DIJEDA, vm.state.value.statusTampilan)
    }

    @Test
    fun gagal_menampilkanPesanLaluCobaLagiOtomatis() = tes {
        val repo = RepositoryPalsu(listOf(deteksi(1, "2026-12-01T02:35:00Z"))).apply { error = "Tidak dapat terhubung" }
        val vm = buatViewModel(repo)
        runCurrent()
        assertEquals(UiState.Gagal("Tidak dapat terhubung"), vm.state.value.konten)
        assertFalse(vm.state.value.online)

        repo.error = null
        advanceTimeBy(5_001)
        assertTrue(vm.state.value.konten is UiState.Berhasil)
    }

    @Test
    fun tombolCobaLagi_langsungMemuatUlang() = tes {
        val repo = RepositoryPalsu(listOf(deteksi(1, "2026-12-01T02:35:00Z"))).apply { error = "Gagal" }
        val vm = buatViewModel(repo)
        runCurrent()
        repo.error = null
        vm.cobaLagi()
        assertEquals(UiState.Memuat, vm.state.value.konten)
        runCurrent()
        assertTrue(vm.state.value.konten is UiState.Berhasil)
    }

    @Test
    fun lifecycleRealtime_mencegahDuplikatDanBerhentiSaatNonaktif() = tes {
        val repo = RepositoryPalsu(listOf(deteksi(1, "2026-12-01T02:35:00Z", rssi = null)))
        val vm = buatViewModel(repo)
        runCurrent()
        assertEquals(1, repo.jumlahLanggananAktif)
        assertEquals(1, repo.totalLangganan)

        // Memanggil aktifkanRealtime() lagi tidak boleh membuat subscription ganda.
        vm.aktifkanRealtime()
        runCurrent()
        assertEquals(1, repo.jumlahLanggananAktif)
        assertEquals(1, repo.totalLangganan)

        // Saat layar tidak aktif, subscription dihentikan.
        vm.nonaktifkanRealtime()
        runCurrent()
        assertEquals(0, repo.jumlahLanggananAktif)

        // Saat kembali ke Beranda, subscription dimulai ulang.
        vm.aktifkanRealtime()
        runCurrent()
        assertEquals(1, repo.jumlahLanggananAktif)
        assertEquals(2, repo.totalLangganan)
    }

    @Test
    fun statusDatabase_terpisahDariStatusPerangkatOnline() = tes {
        val repo = RepositoryPalsu(listOf(deteksi(1, "2026-12-01T02:35:00Z")))
        val vm = buatViewModel(repo)
        runCurrent()
        assertTrue(vm.state.value.online)
        assertEquals(StatusKoneksiDatabase.TERHUBUNG, vm.state.value.statusDatabase)

        // Koneksi database terputus saat data lama sudah tampil.
        repo.statusFlow.value = StatusKoneksiDatabase.TERPUTUS
        runCurrent()
        assertEquals(StatusKoneksiDatabase.TERPUTUS, vm.state.value.statusDatabase)
        assertTrue(vm.state.value.online)
    }

    @Test
    fun notifikasi_tidakDipicuSaatRiwayatAwalDanMematuhiCooldown() = tes {
        val log = mutableListOf<String>()
        val pengirim = object : NotifikasiDeteksi {
            override fun tampilkanTersambung() { log += "connect" }
            override fun tampilkanRuanganTerisi() { log += "occupied" }
        }
        val repo = RepositoryPalsu(
            listOf(deteksi(1, "2026-12-16T12:00:00Z", jumlah = null, terisi = false)),
        ).apply {
            statusFlow.value = StatusKoneksiDatabase.MENGHUBUNGKAN
        }
        sekarang = Instant.parse("2026-12-16T12:00:02Z")
        val vm = BerandaViewModel(
            repository = repo,
            jam = { sekarang },
            notifikasiDeteksi = pengirim,
            preferensiNotifikasi = PreferensiNotifikasiMemori(true),
        ).also { dibuat += it }

        runCurrent()
        assertTrue(log.isEmpty())

        // Aliran Realtime terhubung -> satu notifikasi tersambung
        repo.statusFlow.value = StatusKoneksiDatabase.TERHUBUNG
        runCurrent()
        assertEquals(listOf("connect"), log)

        // Transisi false -> true pada t=2s -> memicu notifikasi hunian
        repo.aliran.emit(deteksi(2, "2026-12-16T12:00:02Z", jumlah = null, terisi = true))
        runCurrent()
        assertEquals(listOf("connect", "occupied"), log)

        // Fluktuasi cepat dalam < 15 detik -> tidak spam
        sekarang = sekarang.plusSeconds(5)
        repo.aliran.emit(deteksi(3, "2026-12-16T12:00:07Z", jumlah = null, terisi = false))
        runCurrent()
        sekarang = sekarang.plusSeconds(5)
        repo.aliran.emit(deteksi(4, "2026-12-16T12:00:12Z", jumlah = null, terisi = true))
        runCurrent()
        assertEquals(listOf("connect", "occupied"), log)
    }
}
