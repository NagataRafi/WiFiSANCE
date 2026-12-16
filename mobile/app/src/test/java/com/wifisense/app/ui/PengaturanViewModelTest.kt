package com.wifisense.app.ui

import com.wifisense.app.AturanDispatcherMain
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.cancel
import com.wifisense.app.RepositoryPalsu
import com.wifisense.app.data.ModeDeteksi
import com.wifisense.app.deteksi
import com.wifisense.app.notifikasi.PreferensiNotifikasiMemori
import com.wifisense.app.ui.pengaturan.InfoPerangkat
import com.wifisense.app.ui.pengaturan.PengaturanViewModel
import com.wifisense.app.ui.pengaturan.StatusKoneksi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class PengaturanViewModelTest {

    @get:Rule
    val main = AturanDispatcherMain()

    @Test
    fun tesBerhasil_terhubungDanInfoPerangkat() = runTest(main.dispatcher) {
        val vm = PengaturanViewModel(RepositoryPalsu(listOf(deteksi(1, "2026-12-01T02:30:00Z"), deteksi(2, "2026-12-01T02:35:00Z"))))
        vm.tesKoneksi()
        assertTrue(vm.state.value.sedangTes)
        assertEquals(StatusKoneksi.MEMERIKSA, vm.state.value.status)
        runCurrent()
        val s = vm.state.value
        assertEquals(StatusKoneksi.TERHUBUNG, s.status)
        assertEquals(
            UiState.Berhasil(
                InfoPerangkat(
                    idEsp32 = "esp32-test",
                    versiModel = "v0.1-test",
                    mode = ModeDeteksi.LIVE,
                    rateHz = 10.0,
                    waktuTerakhir = Instant.parse("2026-12-01T02:35:00Z"),
                ),
            ),
            s.perangkat,
        )
        assertFalse(s.sedangTes)
        assertEquals("Koneksi berhasil.", s.hasilTes)
    }

    @Test
    fun terhubungTanpaData_perangkatKosong() = runTest(main.dispatcher) {
        val vm = PengaturanViewModel(RepositoryPalsu())
        vm.tesKoneksi()
        runCurrent()
        assertEquals(StatusKoneksi.TERHUBUNG, vm.state.value.status)
        assertEquals(UiState.Kosong, vm.state.value.perangkat)
    }

    @Test
    fun tesGagal_terputusDenganPesan() = runTest(main.dispatcher) {
        val vm = PengaturanViewModel(RepositoryPalsu().apply { error = "Tidak dapat terhubung" })
        vm.tesKoneksi()
        runCurrent()
        val s = vm.state.value
        assertEquals(StatusKoneksi.TERPUTUS, s.status)
        assertEquals(UiState.Gagal("Tidak dapat terhubung"), s.perangkat)
        assertEquals("Koneksi gagal: Tidak dapat terhubung", s.hasilTes)
        assertFalse(s.sedangTes)
    }

    @Test
    fun modeDemo_ditampilkanSebagaiModeDemo() = runTest(main.dispatcher) {
        val vm = PengaturanViewModel(RepositoryPalsu(listOf(deteksi(1, "2026-12-01T02:35:00Z")), modeDemo = true))
        vm.tesKoneksi()
        runCurrent()
        assertEquals(StatusKoneksi.MODE_DEMO, vm.state.value.status)
    }

    @Test
    fun tesGanda_diabaikanSaatMasihBerjalan() = runTest(main.dispatcher) {
        val repo = RepositoryPalsu()
        val vm = PengaturanViewModel(repo)
        vm.tesKoneksi()
        vm.tesKoneksi() // ditekan lagi sebelum tes pertama selesai
        runCurrent()
        assertEquals(1, repo.jumlahPanggilanTerbaru)
        assertEquals(StatusKoneksi.TERHUBUNG, vm.state.value.status)
        vm.tesKoneksi() // setelah selesai boleh dites lagi
        runCurrent()
        assertEquals(2, repo.jumlahPanggilanTerbaru)
    }

    @Test
    fun toggleNotifikasi_menyimpanPreferensiDanMemperbaruiState() = runTest(main.dispatcher) {
        val prefs = PreferensiNotifikasiMemori(awal = true)
        val vm = PengaturanViewModel(RepositoryPalsu(), preferensiNotifikasi = prefs)
        runCurrent()
        assertTrue(vm.state.value.notifikasiAktif)

        vm.ubahNotifikasiAktif(false)
        runCurrent()
        assertFalse(vm.state.value.notifikasiAktif)
        assertFalse(prefs.aktif.value)

        vm.ubahNotifikasiAktif(true)
        runCurrent()
        assertTrue(vm.state.value.notifikasiAktif)
        assertTrue(prefs.aktif.value)
        vm.viewModelScope.cancel()
    }
}
