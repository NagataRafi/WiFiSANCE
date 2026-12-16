package com.wifisense.app.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wifisense.app.data.Aturan
import com.wifisense.app.data.Deteksi
import com.wifisense.app.data.DeteksiRepository
import com.wifisense.app.data.StatusTampilan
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

data class DetailRuanganUiState(
    val sedangMemuat: Boolean = false,
    val pesanError: String? = null,
    val deviceId: String = "-",
    val terbaru: Deteksi? = null,
    val statusTampilan: StatusTampilan = StatusTampilan.OFFLINE,
    /** Maksimal 60 kolom terbaru, urut dari terlama ke terbaru (kiri ke kanan). */
    val bufferKolom: List<Deteksi> = emptyList(),
    val lapisan: LapisanHeatmap = LapisanHeatmap.AMPLITUDO,
    val tampilkanInfoHeatmap: Boolean = false,
) {
    val judulJumlahOrang: String
        get() = if (terbaru?.jumlahOrang != null) {
            "Perkiraan eksperimental"
        } else {
            "Jumlah orang belum dapat diperkirakan"
        }

    val subjudulJumlahOrang: String
        get() = if (terbaru?.jumlahOrang != null) {
            "Model jumlah orang belum tervalidasi"
        } else {
            "Model saat ini hanya membedakan ada atau tidaknya orang"
        }

    val kolomProfilLapisan: List<List<Double>?>
        get() = bufferKolom.map { HeatmapCsiMath.profilUntuk(it, lapisan) }

    val adaProfilUntukHeatmap: Boolean
        get() = statusTampilan != StatusTampilan.OFFLINE &&
            kolomProfilLapisan.any { it != null }
}

/**
 * ViewModel khusus sheet Detail Ruangan (hanya membaca; tidak mengubah state Beranda).
 * Memuat 60 baris terbaru perangkat saat dibuka dan memperbarui buffer dari aliran Realtime.
 */
class DetailRuanganViewModel(
    private val repository: DeteksiRepository,
    private val jam: () -> Instant = Instant::now,
    private val intervalCekOnlineMs: Long = 1_000L,
) : ViewModel() {

    private val _state = MutableStateFlow(DetailRuanganUiState())
    val state: StateFlow<DetailRuanganUiState> = _state.asStateFlow()

    private var jobMuat: Job? = null
    private var jobCekOnline: Job? = null
    private var perangkatAktif: String? = null

    fun buka(deviceId: String, deteksiAwal: Deteksi? = null) {
        perangkatAktif = deviceId
        _state.update {
            val statusAwal = deteksiAwal?.let { d ->
                Aturan.statusTampilan(Aturan.esp32Online(d.createdAt, jam()), d.statusSinyal)
            } ?: StatusTampilan.OFFLINE
            it.copy(
                sedangMemuat = true,
                pesanError = null,
                deviceId = deviceId,
                terbaru = deteksiAwal ?: it.terbaru,
                statusTampilan = statusAwal,
            )
        }
        mulaiCekOnline()
        jobMuat?.cancel()
        jobMuat = viewModelScope.launch {
            try {
                val riwayat = repository.ambilTerbaruPerangkat(deviceId, DeteksiRepository.BATAS_PROFIL)
                terapkanBufferAwal(riwayat, deteksiAwal)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        sedangMemuat = false,
                        pesanError = e.pesanUntukPengguna(),
                    )
                }
            }
            // Tetap dengarkan aliran Realtime selama sheet terbuka
            while (true) {
                try {
                    repository.aliranBaru().collect { baru ->
                        if (baru.deviceId == perangkatAktif) {
                            tambahSampel(baru)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    delay(3_000L)
                }
            }
        }
    }

    fun tutup() {
        jobMuat?.cancel()
        jobMuat = null
        jobCekOnline?.cancel()
        jobCekOnline = null
        _state.update { it.copy(tampilkanInfoHeatmap = false) }
    }

    fun pilihLapisan(lapisan: LapisanHeatmap) {
        _state.update { it.copy(lapisan = lapisan) }
    }

    fun bukaInfoHeatmap() {
        _state.update { it.copy(tampilkanInfoHeatmap = true) }
    }

    fun tutupInfoHeatmap() {
        _state.update { it.copy(tampilkanInfoHeatmap = false) }
    }

    internal fun terapkanBufferAwal(daftar: List<Deteksi>, deteksiAwal: Deteksi? = null) {
        val digabung = if (deteksiAwal != null) daftar + deteksiAwal else daftar
        val urutTerbaru = digabung
            .distinctBy { it.id }
            .sortedBy { it.createdAt }
            .takeLast(HeatmapCsiMath.MAKS_KOLOM)
        val terbaru = urutTerbaru.lastOrNull() ?: deteksiAwal
        val online = Aturan.esp32Online(terbaru?.createdAt, jam())
        val statusTampilan = Aturan.statusTampilan(online, terbaru?.statusSinyal)
        _state.update {
            it.copy(
                sedangMemuat = false,
                pesanError = null,
                terbaru = terbaru,
                statusTampilan = statusTampilan,
                bufferKolom = urutTerbaru,
            )
        }
    }

    internal fun tambahSampel(baru: Deteksi) {
        _state.update { lama ->
            val bufferBaru = (lama.bufferKolom + baru)
                .distinctBy { it.id }
                .sortedBy { it.createdAt }
                .takeLast(HeatmapCsiMath.MAKS_KOLOM)
            val terbaru = bufferBaru.lastOrNull() ?: baru
            val online = Aturan.esp32Online(terbaru.createdAt, jam())
            val status = Aturan.statusTampilan(online, terbaru.statusSinyal)
            lama.copy(
                terbaru = terbaru,
                statusTampilan = status,
                bufferKolom = bufferBaru,
            )
        }
    }

    internal fun perbaruiStatusTampilan() {
        _state.update { lama ->
            val terbaru = lama.terbaru
            val online = Aturan.esp32Online(terbaru?.createdAt, jam())
            lama.copy(statusTampilan = Aturan.statusTampilan(online, terbaru?.statusSinyal))
        }
    }

    private fun mulaiCekOnline() {
        if (jobCekOnline?.isActive == true) return
        jobCekOnline = viewModelScope.launch {
            while (true) {
                delay(intervalCekOnlineMs)
                perbaruiStatusTampilan()
            }
        }
    }
}
