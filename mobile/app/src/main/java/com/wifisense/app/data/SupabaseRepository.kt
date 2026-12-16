package com.wifisense.app.data

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.decodeRecord
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger

/**
 * Repository read-only yang membaca tabel `public.deteksi` dari Supabase (Postgrest)
 * dan menerima pembaruan INSERT lewat Supabase Realtime.
 */
class SupabaseRepository(
    private val clientProvider: SupabaseClientProvider,
) : DeteksiRepository {

    constructor(url: String, publishableKey: String) : this(SupabaseClientProvider(url, publishableKey))

    override val modeDemo: Boolean = false

    private val client: SupabaseClient
        get() = clientProvider.client

    private val _statusKoneksi = MutableStateFlow(StatusKoneksiDatabase.MENGHUBUNGKAN)
    override val statusKoneksi: Flow<StatusKoneksiDatabase> = _statusKoneksi.asStateFlow()

    private val nomorChannel = AtomicInteger()

    override suspend fun ambilTerbaru(jumlah: Int): List<Deteksi> = aman {
        val hasil = client.from(TABEL)
            .select {
                order(KOLOM_WAKTU, Order.DESCENDING)
                limit(jumlah.toLong())
            }
            .decodeList<DeteksiDto>()
            .mapNotNull { it.keModel() }
        _statusKoneksi.value = StatusKoneksiDatabase.TERHUBUNG
        hasil
    }

    override suspend fun ambilTerbaruPerangkat(deviceId: String, jumlah: Int): List<Deteksi> = aman {
        val hasil = client.from(TABEL)
            .select {
                filter { eq(KOLOM_PERANGKAT, deviceId) }
                order(KOLOM_WAKTU, Order.DESCENDING)
                limit(jumlah.toLong())
            }
            .decodeList<DeteksiDto>()
            .mapNotNull { it.keModel() }
        _statusKoneksi.value = StatusKoneksiDatabase.TERHUBUNG
        hasil
    }

    override suspend fun ambilRiwayat(dari: Instant?, sampai: Instant?, batas: Int): List<Deteksi> = aman {
        val hasil = client.from(TABEL)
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
        _statusKoneksi.value = StatusKoneksiDatabase.TERHUBUNG
        hasil
    }

    override fun aliranBaru(): Flow<Deteksi> = flow {
        _statusKoneksi.value = StatusKoneksiDatabase.MENGHUBUNGKAN
        val channel = aman { client.channel("deteksi-${nomorChannel.incrementAndGet()}") }
        val sisipan = channel.postgresChangeFlow<PostgresAction.Insert>(schema = "public") { table = TABEL }
        try {
            coroutineScope {
                val pantauStatus = launch {
                    combine(client.realtime.status, channel.status) { statusRt, statusCh ->
                        when {
                            statusRt == Realtime.Status.CONNECTED && statusCh == RealtimeChannel.Status.SUBSCRIBED ->
                                StatusKoneksiDatabase.TERHUBUNG
                            statusRt == Realtime.Status.DISCONNECTED ->
                                StatusKoneksiDatabase.TERPUTUS
                            else -> StatusKoneksiDatabase.MENGHUBUNGKAN
                        }
                    }.collect { _statusKoneksi.value = it }
                }
                try {
                    aman { channel.subscribe(blockUntilSubscribed = true) }
                    _statusKoneksi.value = StatusKoneksiDatabase.TERHUBUNG
                    emitAll(sisipan.mapNotNull { aksi -> runCatching { aksi.decodeRecord<DeteksiDto>().keModel() }.getOrNull() })
                } finally {
                    pantauStatus.cancel()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            _statusKoneksi.value = StatusKoneksiDatabase.TERPUTUS
            throw e
        } finally {
            // Bersihkan channel walaupun coroutine dibatalkan (misal layar Beranda tidak aktif).
            withContext(NonCancellable) { runCatching { client.realtime.removeChannel(channel) } }
        }
    }

    /** Menjalankan [blok] dan mengubah semua error menjadi [GagalMemuatException] berpesan jelas. */
    private suspend fun <T> aman(blok: suspend () -> T): T = try {
        blok()
    } catch (e: CancellationException) {
        throw e
    } catch (e: GagalMemuatException) {
        _statusKoneksi.value = StatusKoneksiDatabase.TERPUTUS
        throw e
    } catch (e: RestException) {
        _statusKoneksi.value = StatusKoneksiDatabase.TERPUTUS
        val pesan = when {
            e.statusCode == 404 || e.error.contains("PGRST205") ->
                "Tabel 'public.$TABEL' belum tersedia di Supabase. Jalankan skema SQL di Supabase Dashboard."
            e.statusCode == 401 || e.statusCode == 403 ->
                "Akses baca ke tabel '$TABEL' ditolak oleh policy RLS."
            else -> "Server menolak permintaan: ${e.error}. Periksa tabel dan policy Supabase."
        }
        throw GagalMemuatException(pesan, e)
    } catch (e: HttpRequestException) {
        _statusKoneksi.value = StatusKoneksiDatabase.TERPUTUS
        throw GagalMemuatException(PESAN_JARINGAN, e)
    } catch (e: IOException) {
        _statusKoneksi.value = StatusKoneksiDatabase.TERPUTUS
        throw GagalMemuatException(PESAN_JARINGAN, e)
    } catch (e: Exception) {
        _statusKoneksi.value = StatusKoneksiDatabase.TERPUTUS
        throw GagalMemuatException("Terjadi kesalahan: ${e.message ?: e::class.simpleName}", e)
    }

    private companion object {
        const val TABEL = "deteksi"
        const val KOLOM_WAKTU = "created_at"
        const val KOLOM_PERANGKAT = "device_id"
        const val PESAN_JARINGAN = "Tidak dapat terhubung ke server. Periksa koneksi internet Anda."
    }
}
