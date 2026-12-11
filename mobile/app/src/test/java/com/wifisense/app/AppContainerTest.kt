package com.wifisense.app

import com.wifisense.app.data.AuthRepository
import com.wifisense.app.data.GagalMemuatException
import com.wifisense.app.data.HasilDaftar
import com.wifisense.app.data.PenggunaAuth
import com.wifisense.app.data.StatusSesi
import com.wifisense.app.data.SupabaseAuthRepository
import com.wifisense.app.data.SupabaseClientProvider
import com.wifisense.app.data.SupabaseRepository
import com.wifisense.app.data.ValidasiAuth
import com.wifisense.app.ui.UiState
import com.wifisense.app.ui.auth.AuthViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AppContainerTest {

    @Test
    fun konfigurasiKosong_tidakMemakaiModeDemo() = runTest {
        val container = AppContainer(supabaseUrl = "", supabaseKey = "")
        assertFalse(container.repository.modeDemo)

        val gagal = runCatching { container.repository.ambilTerbaru(1) }.exceptionOrNull()
        assertTrue(gagal is GagalMemuatException)
    }

    @Test
    fun konfigurasiTerisi_memakaiSupabaseRepositoryDanAuth() {
        val container = AppContainer(
            supabaseUrl = "https://contoh-proyek.supabase.co",
            supabaseKey = "sb_publishable_contoh",
        )
        assertTrue(container.repository is SupabaseRepository)
        assertTrue(container.authRepository is SupabaseAuthRepository)
        assertFalse(container.repository.modeDemo)
    }

    @Test
    fun validasiKonfigurasi_menolakPlaceholderDanHttp() {
        assertFalse(SupabaseClientProvider.konfigurasiTersedia("http://contoh.supabase.co", "key"))
        assertFalse(SupabaseClientProvider.konfigurasiTersedia("https://PROYEK-ANDA.supabase.co", "key"))
        assertFalse(SupabaseClientProvider.konfigurasiTersedia("https://contoh.supabase.co", ""))
        assertTrue(SupabaseClientProvider.konfigurasiTersedia("https://contoh.supabase.co", "sb_publishable_ok"))
    }
}

class ValidasiInputTest {

    @Test
    fun validasiAuth_menolakEmailDanPasswordTidakValid() {
        assertTrue(runCatching { ValidasiAuth.validasiEmail("salah") }.exceptionOrNull() is GagalMemuatException)
        assertTrue(runCatching { ValidasiAuth.validasiPassword("12345") }.exceptionOrNull() is GagalMemuatException)
        assertEquals("tim@wifisense.id", ValidasiAuth.validasiEmail("  tim@wifisense.id "))
        assertEquals("rahasia123", ValidasiAuth.validasiPassword("rahasia123"))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {

    @get:Rule
    val main = AturanDispatcherMain()

    private class AuthRepositoryPalsu : AuthRepository {
        val sesiFlow = MutableStateFlow<StatusSesi>(StatusSesi.BelumMasuk)
        override val statusSesi: Flow<StatusSesi> = sesiFlow
        var perluVerifikasi = false
        var error: String? = null

        override suspend fun daftar(email: String, password: String): HasilDaftar {
            error?.let { throw GagalMemuatException(it) }
            ValidasiAuth.validasiEmail(email)
            ValidasiAuth.validasiPassword(password)
            return if (perluVerifikasi) {
                HasilDaftar.PerluVerifikasiEmail(email)
            } else {
                val p = PenggunaAuth("uid-1", email)
                sesiFlow.value = StatusSesi.Terautentikasi(p)
                HasilDaftar.LangsungMasuk(p)
            }
        }

        override suspend fun masuk(email: String, password: String): PenggunaAuth? {
            error?.let { throw GagalMemuatException(it) }
            ValidasiAuth.validasiEmail(email)
            ValidasiAuth.validasiPassword(password)
            val p = PenggunaAuth("uid-1", email)
            sesiFlow.value = StatusSesi.Terautentikasi(p)
            return p
        }

        override suspend fun keluar() {
            sesiFlow.value = StatusSesi.BelumMasuk
        }

        override suspend fun periksaSesi(): PenggunaAuth? =
            (sesiFlow.value as? StatusSesi.Terautentikasi)?.pengguna
    }

    @Test
    fun loginDanLogout_memperbaruiStatusSesi() = runTest(main.dispatcher) {
        val repo = AuthRepositoryPalsu()
        val vm = AuthViewModel(repo)
        runCurrent()
        assertEquals(StatusSesi.BelumMasuk, vm.state.value.sesi)

        vm.masuk("user@wifisense.id", "password123")
        runCurrent()
        assertTrue(vm.state.value.sesi is StatusSesi.Terautentikasi)
        assertTrue(vm.state.value.operasi is UiState.Berhasil)

        vm.keluar()
        runCurrent()
        assertEquals(StatusSesi.BelumMasuk, vm.state.value.sesi)
    }

    @Test
    fun daftarPerluVerifikasi_menampilkanPesanVerifikasi() = runTest(main.dispatcher) {
        val repo = AuthRepositoryPalsu().apply { perluVerifikasi = true }
        val vm = AuthViewModel(repo)
        vm.daftar("baru@wifisense.id", "password123")
        runCurrent()
        assertTrue(vm.state.value.operasi is UiState.Berhasil)
        assertTrue(vm.state.value.pesanInfo?.contains("verifikasi") == true)
    }
}
