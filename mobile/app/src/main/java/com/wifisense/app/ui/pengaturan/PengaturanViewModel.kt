package com.wifisense.app.ui.pengaturan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wifisense.app.data.DeteksiRepository
import com.wifisense.app.data.ModeDeteksi
import com.wifisense.app.notifikasi.PreferensiNotifikasi
import com.wifisense.app.notifikasi.PreferensiNotifikasiMemori
import com.wifisense.app.ui.UiState
import com.wifisense.app.ui.pesanUntukPengguna
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant

enum class StatusKoneksi { MEMERIKSA, TERHUBUNG, MODE_DEMO, TERPUTUS }

data class InfoPerangkat(
    val idEsp32: String,
    val versiModel: String,
    val mode: ModeDeteksi,
    val rateHz: Double?,
    val waktuTerakhir: Instant,
)

data class PengaturanUiState(
    val status: StatusKoneksi = StatusKoneksi.MEMERIKSA,
    val perangkat: UiState<InfoPerangkat> = UiState.Memuat,
    val sedangTes: Boolean = false,
    /** Hasil tes terakhir untuk ditampilkan di bawah tombol, `null` jika belum pernah dites. */
    val hasilTes: String? = null,
    val notifikasiAktif: Boolean = true,
)

/** ViewModel Pengaturan: mengecek koneksi dan menampilkan info ESP32 & model dari data terakhir. */
class PengaturanViewModel(
    private val repository: DeteksiRepository,
    private val preferensiNotifikasi: PreferensiNotifikasi = PreferensiNotifikasiMemori(),
) : ViewModel() {

    private val _state = MutableStateFlow(
        PengaturanUiState(notifikasiAktif = preferensiNotifikasi.aktif.value),
    )
    val state: StateFlow<PengaturanUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            preferensiNotifikasi.aktif.collect { aktif ->
                _state.update { it.copy(notifikasiAktif = aktif) }
            }
        }
    }

    fun ubahNotifikasiAktif(aktif: Boolean) {
        preferensiNotifikasi.setAktif(aktif)
    }

    /** Mengecek koneksi dengan mengambil satu data terbaru. Diabaikan jika tes sedang berjalan. */
    fun tesKoneksi() {
        if (_state.value.sedangTes) return
        _state.update { it.copy(sedangTes = true, status = StatusKoneksi.MEMERIKSA) }
        viewModelScope.launch {
            val statusBerhasil = if (repository.modeDemo) StatusKoneksi.MODE_DEMO else StatusKoneksi.TERHUBUNG
            val baru = try {
                val terakhir = repository.ambilTerbaru(1).firstOrNull()
                _state.value.copy(
                    status = statusBerhasil,
                    perangkat = terakhir?.let {
                        UiState.Berhasil(
                            InfoPerangkat(
                                idEsp32 = it.deviceId,
                                versiModel = it.versiModel,
                                mode = it.mode,
                                rateHz = it.rateHz,
                                waktuTerakhir = it.createdAt,
                            ),
                        )
                    } ?: UiState.Kosong,
                    sedangTes = false,
                    hasilTes = "Koneksi berhasil.",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val pesan = e.pesanUntukPengguna()
                _state.value.copy(
                    status = if (repository.modeDemo) StatusKoneksi.MODE_DEMO else StatusKoneksi.TERPUTUS,
                    perangkat = UiState.Gagal(pesan),
                    sedangTes = false,
                    hasilTes = "Koneksi gagal: $pesan",
                )
            }
            _state.value = baru
        }
    }
}
