package com.wifisense.app.ui

import com.wifisense.app.AturanDispatcherMain
import com.wifisense.app.RepositoryPalsu
import com.wifisense.app.deteksi
import androidx.lifecycle.viewModelScope
import com.wifisense.app.ui.beranda.BerandaViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class BerandaViewModelTest {

    @get:Rule
    val main = AturanDispatcherMain()

    private var sekarang = Instant.parse("2026-12-01T02:35:10Z")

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
    }

    @Test
    fun dataAda_menampilkanTerbaruDanGrafik7DataUrutWaktu() = tes {
        val data = (1..9).map { deteksi(it.toLong(), "2026-12-01T02:35:0${it}Z", jumlah = it % 4) }
        val vm = buatViewModel(RepositoryPalsu(data.shuffled()))
        runCurrent()
        val konten = vm.state.value.konten as UiState.Berhasil
        assertEquals(9L, konten.data.terbaru.id)
        assertEquals((3..9).map { it % 4 }, konten.data.grafik)
        assertTrue(vm.state.value.online)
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
        assertEquals(-70, konten.data.terbaru.rssi)
        assertEquals(listOf(0, 3), konten.data.grafik)
    }

    @Test
    fun statusOnlineBerubahOfflineSetelah30Detik() = tes {
        val vm = buatViewModel(RepositoryPalsu(listOf(deteksi(1, "2026-12-01T02:35:00Z"))))
        runCurrent()
        assertTrue(vm.state.value.online)
        sekarang = Instant.parse("2026-12-01T02:35:30Z")
        advanceTimeBy(1_001)
        assertFalse(vm.state.value.online)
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
}
