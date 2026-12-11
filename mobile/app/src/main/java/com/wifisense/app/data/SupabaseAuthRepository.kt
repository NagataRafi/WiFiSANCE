package com.wifisense.app.data

import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.exception.AuthErrorCode
import io.github.jan.supabase.auth.exception.AuthRestException
import io.github.jan.supabase.auth.exception.AuthWeakPasswordException
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.exceptions.RestException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * Implementasi [AuthRepository] berbasis Supabase Auth (`auth-kt`).
 *
 * Sesi pengguna disimpan dan dimuat ulang secara otomatis oleh `SettingsSessionManager`
 * bawaan Supabase Kotlin SDK tanpa pernah menyimpan password dalam teks biasa.
 */
class SupabaseAuthRepository(
    private val clientProvider: SupabaseClientProvider,
) : AuthRepository {

    private val auth: Auth
        get() = clientProvider.client.auth

    override val statusSesi: Flow<StatusSesi> by lazy {
        auth.sessionStatus.map { status ->
            when (status) {
                SessionStatus.Initializing -> StatusSesi.Memeriksa
                is SessionStatus.Authenticated -> StatusSesi.Terautentikasi(
                    PenggunaAuth(
                        id = status.session.user?.id.orEmpty(),
                        email = status.session.user?.email,
                    ),
                )
                is SessionStatus.NotAuthenticated -> StatusSesi.BelumMasuk
                is SessionStatus.RefreshFailure -> StatusSesi.GagalMuatUlang(
                    "Sesi kedaluwarsa atau gagal diperbarui. Silakan masuk ulang.",
                )
            }
        }
    }

    override suspend fun daftar(email: String, password: String): HasilDaftar {
        val emailValid = ValidasiAuth.validasiEmail(email)
        val passwordValid = ValidasiAuth.validasiPassword(password)
        return amanAuth {
            auth.signUpWith(Email) {
                this.email = emailValid
                this.password = passwordValid
            }
            val pengguna = penggunaSaatIni()
            if (auth.currentSessionOrNull() != null) {
                HasilDaftar.LangsungMasuk(pengguna)
            } else {
                HasilDaftar.PerluVerifikasiEmail(emailValid)
            }
        }
    }

    override suspend fun masuk(email: String, password: String): PenggunaAuth? {
        val emailValid = ValidasiAuth.validasiEmail(email)
        val passwordValid = ValidasiAuth.validasiPassword(password)
        return amanAuth {
            auth.signInWith(Email) {
                this.email = emailValid
                this.password = passwordValid
            }
            penggunaSaatIni()
        }
    }

    override suspend fun keluar() {
        amanAuth { auth.signOut() }
    }

    override suspend fun periksaSesi(): PenggunaAuth? = amanAuth {
        auth.awaitInitialization()
        penggunaSaatIni()
    }

    private fun penggunaSaatIni(): PenggunaAuth? =
        auth.currentUserOrNull()?.let { PenggunaAuth(id = it.id, email = it.email) }

    private suspend fun <T> amanAuth(blok: suspend () -> T): T = try {
        blok()
    } catch (e: CancellationException) {
        throw e
    } catch (e: GagalMemuatException) {
        throw e
    } catch (e: AuthWeakPasswordException) {
        val alasan = e.reasons.takeIf { it.isNotEmpty() }?.joinToString("; ") ?: e.message
        throw GagalMemuatException("Password terlalu lemah: $alasan", e)
    } catch (e: AuthRestException) {
        val pesan = when (e.errorCode) {
            AuthErrorCode.InvalidCredentials -> "Email atau password salah."
            AuthErrorCode.EmailNotConfirmed -> "Email belum diverifikasi. Periksa kotak masuk email Anda."
            AuthErrorCode.UserAlreadyExists, AuthErrorCode.EmailExists -> "Email sudah terdaftar."
            AuthErrorCode.OverEmailSendRateLimit, AuthErrorCode.OverRequestRateLimit ->
                "Terlalu banyak percobaan. Coba beberapa saat lagi."
            else -> e.message?.takeIf { it.isNotBlank() } ?: "Autentikasi gagal (${e.error})."
        }
        throw GagalMemuatException(pesan, e)
    } catch (e: RestException) {
        throw GagalMemuatException("Server menolak permintaan autentikasi: ${e.error}.", e)
    } catch (e: HttpRequestException) {
        throw GagalMemuatException("Tidak dapat terhubung ke layanan autentikasi. Periksa koneksi internet.", e)
    } catch (e: IOException) {
        throw GagalMemuatException("Tidak dapat terhubung ke layanan autentikasi. Periksa koneksi internet.", e)
    } catch (e: Exception) {
        throw GagalMemuatException("Kesalahan autentikasi: ${e.message ?: e::class.simpleName}", e)
    }
}
