package com.wifisense.app.ui

import com.wifisense.app.AturanDispatcherMain
import com.wifisense.app.RepositoryPalsu
import com.wifisense.app.data.Aturan
import com.wifisense.app.deteksi
import com.wifisense.app.ui.riwayat.RiwayatViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class RiwayatViewModelTest {

    @get:Rule
    val main = AturanDispatcherMain()

    private val zona = ZoneId.of("Asia/Jakarta")
    private val hariIni = LocalDate.of(2026, 12, 1)
    private val data = listOf(
        deteksi(1, "2026-11-30T10:00:00Z", jumlah = 0), // 30 Nov
        deteksi(2, "2026-12-01T02:21:00Z", jumlah = 1), // 01 Des 09:21
        deteksi(3, "2026-12-01T02:35:00Z", jumlah = 2), // 01 Des 09:35
        deteksi(4, "2026-12-01T02:28:00Z", jumlah = 0), // 01 Des 09:28
    )

    private fun buatViewModel(repo: RepositoryPalsu) = RiwayatViewModel(repo, zona, hariIni)

    @Test
    fun defaultHariIni_terbaruDiAtas() = runTest(main.dispatcher) {
        val repo = RepositoryPalsu(data)
        val vm = buatViewModel(repo)
        assertEquals(hariIni, vm.state.value.tanggal)
        vm.muat()
        runCurrent()
        assertEquals(Aturan.rentangHari(hariIni, zona), repo.permintaanRiwayat)
        val konten = vm.state.value.konten as UiState.Berhasil
        assertEquals(listOf(3L, 4L, 2L), konten.data.map { it.id })
    }

    @Test
    fun pilihSemua_menampilkanSemuaTanggal() = runTest(main.dispatcher) {
        val repo = RepositoryPalsu(data)
        val vm = buatViewModel(repo)
        vm.pilihTanggal(null)
        assertEquals(UiState.Memuat, vm.state.value.konten)
        runCurrent()
        assertNull(vm.state.value.tanggal)
        assertEquals(null to null, repo.permintaanRiwayat)
        assertEquals(listOf(3L, 4L, 2L, 1L), (vm.state.value.konten as UiState.Berhasil).data.map { it.id })
    }

    @Test
    fun pilihTanggalTanpaData_menampilkanKosong() = runTest(main.dispatcher) {
        val vm = buatViewModel(RepositoryPalsu(data))
        vm.pilihTanggal(LocalDate.of(2026, 11, 1))
        runCurrent()
        assertEquals(UiState.Kosong, vm.state.value.konten)
    }

    @Test
    fun gagal_menampilkanPesan() = runTest(main.dispatcher) {
        val vm = buatViewModel(RepositoryPalsu(data).apply { error = "Server tidak dapat dijangkau" })
        vm.muat()
        runCurrent()
        assertEquals(UiState.Gagal("Server tidak dapat dijangkau"), vm.state.value.konten)
    }

    @Test
    fun refresh_mematikanIndikatorSetelahSelesai() = runTest(main.dispatcher) {
        val repo = RepositoryPalsu(emptyList())
        val vm = buatViewModel(repo)
        vm.muat()
        runCurrent()
        assertEquals(UiState.Kosong, vm.state.value.konten)

        repo.data = data
        vm.refresh()
        assertEquals(true, vm.state.value.sedangRefresh)
        runCurrent()
        assertFalse(vm.state.value.sedangRefresh)
        assertEquals(3, (vm.state.value.konten as UiState.Berhasil).data.size)
    }
}
