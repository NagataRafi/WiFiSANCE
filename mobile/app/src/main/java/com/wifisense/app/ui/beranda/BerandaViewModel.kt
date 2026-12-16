package com.wifisense.app.ui.beranda

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wifisense.app.data.Aturan
import com.wifisense.app.data.Deteksi
import com.wifisense.app.data.DeteksiRepository
import com.wifisense.app.data.StatusKoneksiDatabase
import com.wifisense.app.data.StatusTampilan
import com.wifisense.app.notifikasi.NotifikasiDeteksi
import com.wifisense.app.notifikasi.PelacakNotifikasi
import com.wifisense.app.notifikasi.PreferensiNotifikasi
import com.wifisense.app.notifikasi.PreferensiNotifikasiMemori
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

enum class ModeGrafik {
    JUMLAH_ORANG,
    STATUS_RUANGAN,
}

/** Data yang ditampilkan di Beranda. [grafik] urut dari terlama ke terbaru. */
data class DataBeranda(
    val terbaru: Deteksi,
    val grafik: List<Int>,
    val modeGrafik: ModeGrafik = ModeGrafik.JUMLAH_ORANG,
    val teksHunian: String = Aturan.teksHunian(terbaru.jumlahOrang, terbaru.terisi),
)

data class BerandaUiState(
    val konten: UiState<DataBeranda> = UiState.Memuat,
    /** `true` jika data terakhir berumur < 10 detik. */
    val online: Boolean = false,
    /** Status tampilan gabungan antara umur data (< 10 detik) dan `signal_status`. */
    val statusTampilan: StatusTampilan = StatusTampilan.OFFLINE,
    /** Status koneksi ke database & Realtime Supabase (terpisah dari status perangkat). */
    val statusDatabase: StatusKoneksiDatabase = StatusKoneksiDatabase.MENGHUBUNGKAN,
    val pesanKoneksiDatabase: String? = null,
)

/**
 * ViewModel Beranda: memuat 7 data terakhir, lalu mendengarkan data baru secara realtime
 * selama layar Beranda aktif.
 * Jika koneksi putus, otomatis mencoba lagi setiap [jedaCobaLagiMs] tanpa membuat aplikasi crash.
 * Status tampilan perangkat dihitung ulang setiap [intervalCekOnlineMs].
 */
class BerandaViewModel(
    private val repository: DeteksiRepository,
    private val jam: () -> Instant = Instant::now,
    private val intervalCekOnlineMs: Long = 1_000L,
    private val jedaCobaLagiMs: Long = 5_000L,
    notifikasiDeteksi: NotifikasiDeteksi? = null,
    private val preferensiNotifikasi: PreferensiNotifikasi = PreferensiNotifikasiMemori(),
) : ViewModel() {

    private val _state = MutableStateFlow(BerandaUiState())
    val state: StateFlow<BerandaUiState> = _state.asStateFlow()

    private val pelacakNotifikasi = PelacakNotifikasi(
        pengirim = notifikasiDeteksi,
        notifikasiAktif = { preferensiNotifikasi.aktif.value },
        modeDemo = { repository.modeDemo },
        jam = jam,
    )

    /** Data terbaru di depan, maksimal [JUMLAH_GRAFIK]. */
    private var dataTerakhir: List<Deteksi> = emptyList()
    private var jobData: Job? = null

    init {
        aktifkanRealtime()
        viewModelScope.launch {
            repository.statusKoneksi.collect { statusDb ->
                _state.update { stateLama ->
                    stateLama.copy(
                        statusDatabase = statusDb,
                        pesanKoneksiDatabase = if (statusDb == StatusKoneksiDatabase.TERHUBUNG) null else stateLama.pesanKoneksiDatabase,
                    )
                }
                pelacakNotifikasi.perbaruiStatusKoneksi(statusDb)
            }
        }
        viewModelScope.launch {
            while (true) {
                perbaruiOnline()
                delay(intervalCekOnlineMs)
            }
        }
    }

    /** Memulai subscription Realtime jika belum aktif (mencegah subscription ganda). */
    fun aktifkanRealtime() {
        if (jobData?.isActive == true) return
        mulai()
    }

    /** Menghentikan subscription Realtime ketika layar Beranda tidak aktif. */
    fun nonaktifkanRealtime() {
        jobData?.cancel()
        jobData = null
        pelacakNotifikasi.hentikanRealtime()
    }

    /** Dipanggil dari tombol "Coba Lagi". */
    fun cobaLagi() {
        _state.update {
            it.copy(
                konten = if (dataTerakhir.isEmpty()) UiState.Memuat else it.konten,
                statusDatabase = StatusKoneksiDatabase.MENGHUBUNGKAN,
                pesanKoneksiDatabase = null,
            )
        }
        nonaktifkanRealtime()
        mulai()
    }

    private fun mulai() {
        jobData?.cancel()
        jobData = viewModelScope.launch {
            while (true) {
                try {
                    _state.update { it.copy(statusDatabase = StatusKoneksiDatabase.MENGHUBUNGKAN) }
                    dataTerakhir = repository.ambilTerbaru(JUMLAH_GRAFIK).sortedByDescending { it.createdAt }
                    pelacakNotifikasi.catatRiwayatAwal(dataTerakhir.firstOrNull())
                    _state.update {
                        it.copy(
                            statusDatabase = StatusKoneksiDatabase.TERHUBUNG,
                            pesanKoneksiDatabase = null,
                        )
                    }
                    tampilkan()
                    pelacakNotifikasi.mulaiRealtime(StatusKoneksiDatabase.MENGHUBUNGKAN)
                    repository.aliranBaru().collect { tambah(it) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    pelacakNotifikasi.hentikanRealtime()
                    pelacakNotifikasi.perbaruiStatusKoneksi(StatusKoneksiDatabase.TERPUTUS)
                    val pesan = e.pesanUntukPengguna()
                    _state.update {
                        it.copy(
                            statusDatabase = StatusKoneksiDatabase.TERPUTUS,
                            pesanKoneksiDatabase = pesan,
                            konten = if (dataTerakhir.isEmpty()) UiState.Gagal(pesan) else it.konten,
                        )
                    }
                }
                delay(jedaCobaLagiMs)
            }
        }
    }

    private fun tambah(baru: Deteksi) {
        pelacakNotifikasi.perbaruiStatusKoneksi(_state.value.statusDatabase)
        val sudahAda = dataTerakhir.any { it.id == baru.id }
        dataTerakhir = (listOf(baru) + dataTerakhir)
            .distinctBy { it.id }
            .sortedByDescending { it.createdAt }
            .take(JUMLAH_GRAFIK)
        tampilkan()
        if (!sudahAda) {
            pelacakNotifikasi.prosesDeteksiRealtime(baru)
        }
    }

    private fun tampilkan() {
        val konten = if (dataTerakhir.isEmpty()) {
            UiState.Kosong
        } else {
            val terbaru = dataTerakhir.first()
            val urutWaktu = dataTerakhir.asReversed()
            val semuaAdaJumlah = urutWaktu.all { it.jumlahOrang != null }
            val (grafik, modeGrafik) = if (semuaAdaJumlah) {
                urutWaktu.map { it.jumlahOrang!! } to ModeGrafik.JUMLAH_ORANG
            } else {
                urutWaktu.map { if (it.terisi) 1 else 0 } to ModeGrafik.STATUS_RUANGAN
            }
            UiState.Berhasil(
                DataBeranda(
                    terbaru = terbaru,
                    grafik = grafik,
                    modeGrafik = modeGrafik,
                    teksHunian = Aturan.teksHunian(terbaru.jumlahOrang, terbaru.terisi),
                ),
            )
        }
        _state.update { it.copy(konten = konten) }
        perbaruiOnline()
    }

    private fun perbaruiOnline() {
        val terbaru = dataTerakhir.firstOrNull()
        val online = Aturan.esp32Online(terbaru?.createdAt, jam())
        val statusTampilan = Aturan.statusTampilan(online, terbaru?.statusSinyal)
        _state.update { it.copy(online = online, statusTampilan = statusTampilan) }
    }

    companion object {
        const val JUMLAH_GRAFIK = 7
    }
}
