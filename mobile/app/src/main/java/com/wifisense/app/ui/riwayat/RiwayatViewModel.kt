package com.wifisense.app.ui.riwayat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wifisense.app.data.Aturan
import com.wifisense.app.data.Deteksi
import com.wifisense.app.data.DeteksiRepository
import com.wifisense.app.ui.UiState
import com.wifisense.app.ui.pesanUntukPengguna
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

data class RiwayatUiState(
    val konten: UiState<List<Deteksi>> = UiState.Memuat,
    /** Tanggal filter; `null` berarti semua tanggal. */
    val tanggal: LocalDate?,
    val sedangRefresh: Boolean = false,
)

/** ViewModel Riwayat: memuat daftar deteksi per tanggal (default hari ini), terbaru di atas. */
class RiwayatViewModel(
    private val repository: DeteksiRepository,
    private val zona: ZoneId = ZoneId.systemDefault(),
    hariIni: LocalDate = LocalDate.now(zona),
) : ViewModel() {

    private val _state = MutableStateFlow(RiwayatUiState(tanggal = hariIni))
    val state: StateFlow<RiwayatUiState> = _state.asStateFlow()

    private var jobMuat: Job? = null

    /** Memuat data. Jika data sudah tampil, data lama tetap terlihat selama memuat. */
    fun muat() {
        if (_state.value.konten !is UiState.Berhasil) _state.update { it.copy(konten = UiState.Memuat) }
        jalankan()
    }

    /** Tarik ke bawah untuk refresh. */
    fun refresh() {
        _state.update { it.copy(sedangRefresh = true) }
        jalankan()
    }

    /** Mengganti filter tanggal (`null` = semua). */
    fun pilihTanggal(tanggal: LocalDate?) {
        _state.update { it.copy(tanggal = tanggal, konten = UiState.Memuat) }
        jalankan()
    }

    private fun jalankan() {
        jobMuat?.cancel()
        jobMuat = viewModelScope.launch {
            val tanggal = _state.value.tanggal
            val konten = try {
                val (dari, sampai) = tanggal?.let { Aturan.rentangHari(it, zona) } ?: (null to null)
                val data = Aturan.saringPerTanggal(repository.ambilRiwayat(dari, sampai), tanggal, zona)
                if (data.isEmpty()) UiState.Kosong else UiState.Berhasil(data)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                UiState.Gagal(e.pesanUntukPengguna())
            }
            _state.update { it.copy(konten = konten, sedangRefresh = false) }
        }
    }
}
