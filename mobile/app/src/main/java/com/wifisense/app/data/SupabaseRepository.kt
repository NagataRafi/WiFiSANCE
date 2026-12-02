package com.wifisense.app.data

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.decodeRecord
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import io.github.jan.supabase.serializer.KotlinXSerializer
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.IOException
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger

/**
 * Repository yang membaca tabel `deteksi` dari Supabase (Postgrest) dan menerima
 * data baru lewat Realtime.
 *
 * Client dibuat secara lazy di dalam blok [aman], sehingga URL yang salah menjadi pesan
 * error di layar, bukan crash. OkHttp dipakai karena Realtime membutuhkan WebSocket.
 */
class SupabaseRepository(private val url: String, private val anonKey: String) : DeteksiRepository {

    override val modeDemo: Boolean = false

    private val client: SupabaseClient by lazy {
        createSupabaseClient(url, anonKey) {
            httpEngine = OkHttp.create()
            defaultSerializer = KotlinXSerializer(Json { ignoreUnknownKeys = true; coerceInputValues = true })
            install(Postgrest)
            install(Realtime)
        }
    }

    private val nomorChannel = AtomicInteger()

    override suspend fun ambilTerbaru(jumlah: Int): List<Deteksi> = aman {
        client.from(TABEL)
            .select {
                order(KOLOM_WAKTU, Order.DESCENDING)
                limit(jumlah.toLong())
            }
            .decodeList<DeteksiDto>()
            .mapNotNull { it.keModel() }
    }

    override suspend fun ambilRiwayat(dari: Instant?, sampai: Instant?, batas: Int): List<Deteksi> = aman {
        client.from(TABEL)
            .select {
                filter {
                    if (dari != null) gte(KOLOM_WAKTU, dari.toString())
                    if (sampai != null) lt(KOLOM_WAKTU, sampai.toString())
                }
                order(KOLOM_WAKTU, Order.DESCENDING)
                limit(batas.toLong())
            }
            .decodeList<DeteksiDto>()
            .mapNotNull { it.keModel() }
    }

    override fun aliranBaru(): Flow<Deteksi> = flow {
        val channel = aman { client.channel("deteksi-${nomorChannel.incrementAndGet()}") }
        val sisipan = channel.postgresChangeFlow<PostgresAction.Insert>(schema = "public") { table = TABEL }
        try {
            aman { channel.subscribe() }
            emitAll(sisipan.mapNotNull { aksi -> runCatching { aksi.decodeRecord<DeteksiDto>().keModel() }.getOrNull() })
        } finally {
            // Bersihkan channel walaupun coroutine dibatalkan (misal layar ditutup).
            withContext(NonCancellable) { runCatching { client.realtime.removeChannel(channel) } }
        }
    }

    /** Menjalankan [blok] dan mengubah semua error menjadi [GagalMemuatException] berpesan jelas. */
    private suspend fun <T> aman(blok: suspend () -> T): T = try {
        blok()
    } catch (e: CancellationException) {
        throw e
    } catch (e: RestException) {
        throw GagalMemuatException("Server menolak permintaan: ${e.error}. Periksa tabel dan policy Supabase.", e)
    } catch (e: HttpRequestException) {
        throw GagalMemuatException(PESAN_JARINGAN, e)
    } catch (e: IOException) {
        throw GagalMemuatException(PESAN_JARINGAN, e)
    } catch (e: Exception) {
        throw GagalMemuatException("Terjadi kesalahan: ${e.message ?: e::class.simpleName}", e)
    }

    private companion object {
        const val TABEL = "deteksi"
        const val KOLOM_WAKTU = "created_at"
        const val PESAN_JARINGAN = "Tidak dapat terhubung ke server. Periksa koneksi internet Anda."
    }
}
