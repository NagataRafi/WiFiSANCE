package com.wifisense.app

import android.content.Context
import com.wifisense.app.data.AuthRepository
import com.wifisense.app.data.Deteksi
import com.wifisense.app.data.DeteksiRepository
import com.wifisense.app.data.GagalMemuatException
import com.wifisense.app.data.HasilDaftar
import com.wifisense.app.data.PenggunaAuth
import com.wifisense.app.data.StatusKoneksiDatabase
import com.wifisense.app.data.StatusSesi
import com.wifisense.app.data.SupabaseAuthRepository
import com.wifisense.app.data.SupabaseClientProvider
import com.wifisense.app.data.SupabaseRepository
import com.wifisense.app.notifikasi.DeteksiNotificationHelper
import com.wifisense.app.notifikasi.NotifikasiDeteksi
import com.wifisense.app.notifikasi.PreferensiNotifikasi
import com.wifisense.app.notifikasi.PreferensiNotifikasiMemori
import com.wifisense.app.notifikasi.SharedPreferencesNotifikasi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import java.time.Instant

/**
 * Wadah dependency manual (pengganti Hilt). Dibuat sekali di [WiFiSenseApp].
 * Mengelola satu [SupabaseClientProvider] bersama untuk Database, Realtime, dan Auth.
 */
class AppContainer(
    supabaseUrl: String = BuildConfig.SUPABASE_URL,
    supabaseKey: String = BuildConfig.SUPABASE_PUBLISHABLE_KEY,
    applicationContext: Context? = null,
) {
    private val clientProvider: SupabaseClientProvider? =
        if (SupabaseClientProvider.konfigurasiTersedia(supabaseUrl, supabaseKey)) {
            SupabaseClientProvider(supabaseUrl, supabaseKey)
        } else {
            null
        }

    val repository: DeteksiRepository =
        clientProvider?.let(::SupabaseRepository) ?: SupabaseBelumDikonfigurasiRepository()

    val authRepository: AuthRepository =
        clientProvider?.let(::SupabaseAuthRepository) ?: AuthBelumDikonfigurasiRepository()

    val preferensiNotifikasi: PreferensiNotifikasi =
        applicationContext?.let(::SharedPreferencesNotifikasi) ?: PreferensiNotifikasiMemori()

    val notifikasiDeteksi: NotifikasiDeteksi? =
        applicationContext?.let(::DeteksiNotificationHelper)

    val versiAplikasi: String = BuildConfig.VERSION_NAME
}

private const val PESAN_BELUM_KONFIG =
    "Konfigurasi Supabase belum tersedia. Isi SUPABASE_URL dan SUPABASE_PUBLISHABLE_KEY di local.properties."

private class SupabaseBelumDikonfigurasiRepository : DeteksiRepository {
    override val modeDemo: Boolean = false

    override val statusKoneksi: Flow<StatusKoneksiDatabase> = flowOf(StatusKoneksiDatabase.TERPUTUS)

    override suspend fun ambilTerbaru(jumlah: Int): List<Deteksi> = throw GagalMemuatException(PESAN_BELUM_KONFIG)

    override suspend fun ambilTerbaruPerangkat(deviceId: String, jumlah: Int): List<Deteksi> =
        throw GagalMemuatException(PESAN_BELUM_KONFIG)

    override suspend fun ambilRiwayat(dari: Instant?, sampai: Instant?, batas: Int): List<Deteksi> =
        throw GagalMemuatException(PESAN_BELUM_KONFIG)

    override fun aliranBaru(): Flow<Deteksi> = flow { throw GagalMemuatException(PESAN_BELUM_KONFIG) }
}

private class AuthBelumDikonfigurasiRepository : AuthRepository {
    override val statusSesi: Flow<StatusSesi> = flowOf(StatusSesi.BelumMasuk)

    override suspend fun daftar(email: String, password: String): HasilDaftar =
        throw GagalMemuatException(PESAN_BELUM_KONFIG)

    override suspend fun masuk(email: String, password: String): PenggunaAuth? =
        throw GagalMemuatException(PESAN_BELUM_KONFIG)

    override suspend fun keluar() = throw GagalMemuatException(PESAN_BELUM_KONFIG)

    override suspend fun periksaSesi(): PenggunaAuth? = null
}
