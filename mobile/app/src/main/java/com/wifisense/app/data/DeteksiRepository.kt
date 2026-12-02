package com.wifisense.app.data

import kotlinx.coroutines.flow.Flow
import java.time.Instant

/** Sumber data deteksi. Diimplementasikan oleh [SupabaseRepository] dan [DemoRepository]. */
interface DeteksiRepository {

    /** `true` jika memakai data dummy (Supabase belum dikonfigurasi). */
    val modeDemo: Boolean

    /**
     * Mengambil [jumlah] data paling baru, urut dari yang terbaru.
     * Melempar [GagalMemuatException] jika gagal.
     */
    suspend fun ambilTerbaru(jumlah: Int): List<Deteksi>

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
    }
}

/** Error yang pesannya sudah siap ditampilkan ke pengguna. */
class GagalMemuatException(pesan: String, penyebab: Throwable? = null) : Exception(pesan, penyebab)
