package com.wifisense.app.ui.beranda

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wifisense.app.data.Aturan
import com.wifisense.app.data.Deteksi
import com.wifisense.app.data.DeteksiRepository
import com.wifisense.app.ui.UiState
import com.wifisense.app.ui.pesanUntukPengguna
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant

/** Data yang ditampilkan di Beranda. [grafik] urut dari terlama ke terbaru. */
data class DataBeranda(val terbaru: Deteksi, val grafik: List<Int>)

data class BerandaUiState(
    val konten: UiState<DataBeranda> = UiState.Memuat,
    val online: Boolean = false,
)

/**
 * ViewModel Beranda: memuat 7 data terakhir, lalu mendengarkan data baru secara realtime.
 * Jika koneksi putus, otomatis mencoba lagi setiap [jedaCobaLagiMs] tanpa membuat aplikasi crash.
 * Status Online/Offline dihitung ulang setiap [intervalCekOnlineMs].
 */
class BerandaViewModel(
    private val repository: DeteksiRepository,
    private val jam: () -> Instant = Instant::now,
    private val intervalCekOnlineMs: Long = 1_000L,
    private val jedaCobaLagiMs: Long = 5_000L,
) : ViewModel() {

    private val _state = MutableStateFlow(BerandaUiState())
    val state: StateFlow<BerandaUiState> = _state.asStateFlow()

    /** Data terbaru di depan, maksimal [JUMLAH_GRAFIK]. */
    private var dataTerakhir: List<Deteksi> = emptyList()
    private var jobData: Job? = null

    init {
        mulai()
        viewModelScope.launch {
            while (true) {
                perbaruiOnline()
                delay(intervalCekOnlineMs)
            }
        }
    }

    /** Dipanggil dari tombol "Coba Lagi". */
    fun cobaLagi() {
        _state.update { it.copy(konten = UiState.Memuat) }
        mulai()
    }

    private fun mulai() {
        jobData?.cancel()
        jobData = viewModelScope.launch {
            while (true) {
                try {
                    dataTerakhir = repository.ambilTerbaru(JUMLAH_GRAFIK).sortedByDescending { it.createdAt }
                    tampilkan()
                    repository.aliranBaru().collect { tambah(it) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Data lama tetap ditampilkan; status akan menjadi Offline dengan sendirinya.
                    if (dataTerakhir.isEmpty()) _state.update { it.copy(konten = UiState.Gagal(e.pesanUntukPengguna())) }
                }
                delay(jedaCobaLagiMs)
            }
        }
    }

    private fun tambah(baru: Deteksi) {
        dataTerakhir = (listOf(baru) + dataTerakhir)
            .distinctBy { it.id }
            .sortedByDescending { it.createdAt }
            .take(JUMLAH_GRAFIK)
        tampilkan()
    }

    private fun tampilkan() {
        val konten = if (dataTerakhir.isEmpty()) {
            UiState.Kosong
        } else {
            UiState.Berhasil(DataBeranda(dataTerakhir.first(), dataTerakhir.asReversed().map { it.jumlahOrang }))
        }
        _state.update { it.copy(konten = konten) }
        perbaruiOnline()
    }

    private fun perbaruiOnline() {
        val online = Aturan.esp32Online(dataTerakhir.firstOrNull()?.createdAt, jam())
        _state.update { it.copy(online = online) }
    }

    companion object {
        const val JUMLAH_GRAFIK = 7
    }
}
