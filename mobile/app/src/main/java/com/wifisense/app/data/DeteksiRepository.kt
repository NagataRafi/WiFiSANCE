package com.wifisense.app.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.time.Instant

/** Status koneksi database/Realtime Supabase (terpisah dari status aktif perangkat ESP32). */
enum class StatusKoneksiDatabase {
    MENGHUBUNGKAN,
    TERHUBUNG,
    TERPUTUS,
}

/** Sumber data deteksi (hanya baca / SELECT + Realtime). */
interface DeteksiRepository {

    /** `true` jika memakai data simulasi (dinonaktifkan untuk mode produksi). */
    val modeDemo: Boolean

    /** Aliran status koneksi database/Realtime Supabase. */
    val statusKoneksi: Flow<StatusKoneksiDatabase>
        get() = flowOf(StatusKoneksiDatabase.TERHUBUNG)

    /**
     * Mengambil [jumlah] data paling baru, urut dari yang terbaru.
     * Melempar [GagalMemuatException] jika gagal.
     */
    suspend fun ambilTerbaru(jumlah: Int): List<Deteksi>

    /**
     * Mengambil hingga [jumlah] baris terbaru untuk [deviceId] beserta profil CSI,
     * urut dari yang terbaru. Melempar [GagalMemuatException] jika gagal.
     */
    suspend fun ambilTerbaruPerangkat(deviceId: String, jumlah: Int = BATAS_PROFIL): List<Deteksi>

    /**
     * Mengambil riwayat dengan `dari <= created_at < sampai` (`null` = tanpa batas),
     * urut dari yang terbaru, maksimal [batas] baris.
     * Melempar [GagalMemuatException] jika gagal.
     */
    suspend fun ambilRiwayat(dari: Instant?, sampai: Instant?, batas: Int = BATAS_RIWAYAT): List<Deteksi>

    /** Aliran data baru secara realtime. Bisa melempar [GagalMemuatException] saat koneksi putus. */
    fun aliranBaru(): Flow<Deteksi>

    companion object {
        const val BATAS_RIWAYAT = 300
        const val BATAS_PROFIL = 60
    }
}

/** Error yang pesannya sudah siap ditampilkan ke pengguna. */
class GagalMemuatException(pesan: String, penyebab: Throwable? = null) : Exception(pesan, penyebab)
