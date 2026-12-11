package com.wifisense.app.data

import kotlinx.coroutines.flow.Flow

/** Informasi ringkas pengguna terautentikasi (tanpa menyimpan password). */
data class PenggunaAuth(
    val id: String,
    val email: String?,
)

/** Status sesi autentikasi Supabase pada aplikasi. */
sealed interface StatusSesi {
    data object Memeriksa : StatusSesi
    data class Terautentikasi(val pengguna: PenggunaAuth) : StatusSesi
    data object BelumMasuk : StatusSesi
    data class GagalMuatUlang(val pesan: String) : StatusSesi
}

/** Hasil pendaftaran akun email/password. */
sealed interface HasilDaftar {
    data class LangsungMasuk(val pengguna: PenggunaAuth?) : HasilDaftar
    data class PerluVerifikasiEmail(val email: String) : HasilDaftar
}

/** Kontrak autentikasi pengguna (Login, Register, Logout, dan pemantauan sesi). */
interface AuthRepository {
    val statusSesi: Flow<StatusSesi>

    suspend fun daftar(email: String, password: String): HasilDaftar

    suspend fun masuk(email: String, password: String): PenggunaAuth?

    suspend fun keluar()

    suspend fun periksaSesi(): PenggunaAuth?
}

/** Validasi input autentikasi sebelum dikirim ke Supabase. */
object ValidasiAuth {
    private val POLA_EMAIL = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    const val PANJANG_MIN_PASSWORD = 6

    fun validasiEmail(email: String): String {
        val bersih = email.trim()
        if (bersih.isBlank()) throw GagalMemuatException("Email wajib diisi.")
        if (!POLA_EMAIL.matches(bersih)) throw GagalMemuatException("Format email tidak valid.")
        return bersih
    }

    fun validasiPassword(password: String): String {
        if (password.isBlank()) throw GagalMemuatException("Password wajib diisi.")
        if (password.length < PANJANG_MIN_PASSWORD) {
            throw GagalMemuatException("Password minimal $PANJANG_MIN_PASSWORD karakter.")
        }
        return password
    }
}
