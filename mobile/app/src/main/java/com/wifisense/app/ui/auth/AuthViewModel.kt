package com.wifisense.app.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wifisense.app.data.AuthRepository
import com.wifisense.app.data.HasilDaftar
import com.wifisense.app.data.PenggunaAuth
import com.wifisense.app.data.StatusSesi
import com.wifisense.app.ui.UiState
import com.wifisense.app.ui.pesanUntukPengguna
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuthUiState(
    val sesi: StatusSesi = StatusSesi.Memeriksa,
    val operasi: UiState<PenggunaAuth?> = UiState.Kosong,
    val pesanInfo: String? = null,
)

/**
 * ViewModel autentikasi pengguna (Register, Login, Logout, cek & pertahankan sesi).
 * Tidak pernah menyimpan password pada state.
 */
class AuthViewModel(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(AuthUiState())
    val state: StateFlow<AuthUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            authRepository.statusSesi.collect { status ->
                _state.update { it.copy(sesi = status) }
            }
        }
    }

    fun periksaSesi() {
        viewModelScope.launch {
            try {
                val pengguna = authRepository.periksaSesi()
                _state.update { it.copy(operasi = UiState.Berhasil(pengguna)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(operasi = UiState.Gagal(e.pesanUntukPengguna())) }
            }
        }
    }

    fun daftar(email: String, password: String) {
        _state.update { it.copy(operasi = UiState.Memuat, pesanInfo = null) }
        viewModelScope.launch {
            try {
                when (val hasil = authRepository.daftar(email, password)) {
                    is HasilDaftar.LangsungMasuk -> _state.update {
                        it.copy(operasi = UiState.Berhasil(hasil.pengguna), pesanInfo = "Pendaftaran berhasil.")
                    }
                    is HasilDaftar.PerluVerifikasiEmail -> _state.update {
                        it.copy(
                            operasi = UiState.Berhasil(null),
                            pesanInfo = "Pendaftaran berhasil. Silakan verifikasi email ${hasil.email}.",
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(operasi = UiState.Gagal(e.pesanUntukPengguna())) }
            }
        }
    }

    fun masuk(email: String, password: String) {
        _state.update { it.copy(operasi = UiState.Memuat, pesanInfo = null) }
        viewModelScope.launch {
            try {
                val pengguna = authRepository.masuk(email, password)
                _state.update { it.copy(operasi = UiState.Berhasil(pengguna), pesanInfo = "Login berhasil.") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(operasi = UiState.Gagal(e.pesanUntukPengguna())) }
            }
        }
    }

    fun keluar() {
        _state.update { it.copy(operasi = UiState.Memuat, pesanInfo = null) }
        viewModelScope.launch {
            try {
                authRepository.keluar()
                _state.update { it.copy(operasi = UiState.Kosong, pesanInfo = "Berhasil keluar.") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(operasi = UiState.Gagal(e.pesanUntukPengguna())) }
            }
        }
    }

    fun bersihkanPesan() {
        _state.update { it.copy(pesanInfo = null) }
    }
}
