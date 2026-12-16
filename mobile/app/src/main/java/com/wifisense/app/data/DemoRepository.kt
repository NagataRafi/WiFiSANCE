package com.wifisense.app.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Duration
import java.time.Instant
import kotlin.random.Random

/**
 * Repository Mode Demo: dipakai jika URL/key Supabase kosong.
 *
 * Data dibuat berdasarkan waktu: setiap [interval] (3 detik) ada satu data acak baru
 * (0–3 orang). Riwayat 2 hari terakhir diisi otomatis agar filter tanggal bisa dicoba.
 */
class DemoRepository(
    private val jam: () -> Instant = Instant::now,
    private val acak: Random = Random.Default,
    private val interval: Duration = Duration.ofSeconds(3),
) : DeteksiRepository {

    override val modeDemo: Boolean = true

    private val kunci = Mutex()
    private val data = ArrayList<Deteksi>() // selalu urut dari yang terlama
    private var idBerikut = 1L

    override suspend fun ambilTerbaru(jumlah: Int): List<Deteksi> = kunci.withLock {
        sinkronkan()
        data.takeLast(jumlah).asReversed()
    }

    override suspend fun ambilTerbaruPerangkat(deviceId: String, jumlah: Int): List<Deteksi> = kunci.withLock {
        sinkronkan()
        data.asReversed().filter { it.deviceId == deviceId }.take(jumlah)
    }

    override suspend fun ambilRiwayat(dari: Instant?, sampai: Instant?, batas: Int): List<Deteksi> = kunci.withLock {
        sinkronkan()
        data.filter { (dari == null || !it.createdAt.isBefore(dari)) && (sampai == null || it.createdAt.isBefore(sampai)) }
            .asReversed()
            .take(batas)
    }

    override fun aliranBaru(): Flow<Deteksi> = flow {
        var idTerakhir = kunci.withLock {
            sinkronkan()
            data.last().id
        }
        while (true) {
            delay(interval.toMillis())
            val baru = kunci.withLock {
                sinkronkan()
                data.filter { it.id > idTerakhir }
            }
            baru.forEach { emit(it) }
            idTerakhir = baru.lastOrNull()?.id ?: idTerakhir
        }
    }

    /** Membuat data yang "seharusnya" sudah ada sampai saat ini. Wajib dipanggil saat [kunci] dipegang. */
    private fun sinkronkan() {
        val sekarang = jam()
        if (data.isEmpty()) {
            // Riwayat jarang (tiap 10 menit) selama 2 hari, ditutup satu data tepat "sekarang".
            var t = sekarang.minus(LAMA_RIWAYAT)
            while (t.isBefore(sekarang.minus(JARAK_RIWAYAT))) {
                tambah(t)
                t = t.plus(JARAK_RIWAYAT)
            }
            tambah(sekarang)
            return
        }
        var berikut = data.last().createdAt.plus(interval)
        // Jika aplikasi lama tidak dibuka, cukup buat data 1 menit terakhir.
        val batasAwal = sekarang.minus(Duration.ofMinutes(1))
        if (berikut.isBefore(batasAwal)) berikut = batasAwal
        while (!berikut.isAfter(sekarang)) {
            tambah(berikut)
            berikut = berikut.plus(interval)
        }
        val batasSimpan = sekarang.minus(LAMA_RIWAYAT).minus(Duration.ofDays(1))
        data.removeAll { it.createdAt.isBefore(batasSimpan) }
    }

    private fun tambah(waktu: Instant) {
        val sebelumnya = data.lastOrNull()?.let { it.jumlahOrang ?: if (it.terisi) 1 else 0 } ?: 0
        val perkiraan = jumlahBerikut(sebelumnya, acak)
        val sembunyikanJumlah = acak.nextInt(4) == 0
        val indeksLangkah = idBerikut.toInt()
        val profilAmpSintetis = List(DeteksiDto.PANJANG_PROFIL) { sub ->
            val dasar = 14.0 + perkiraan * 3.0 + kotlin.math.sin((indeksLangkah * 0.25) + sub * 0.18) * 4.5
            (dasar + acak.nextDouble(-1.2, 1.2)).coerceAtLeast(0.5)
        }
        val profilVarSintetis = List(DeteksiDto.PANJANG_PROFIL) { sub ->
            val dasarVar = 1.2 + perkiraan * 0.9 + kotlin.math.cos((indeksLangkah * 0.2) + sub * 0.15) * 0.8
            (dasarVar + acak.nextDouble(0.0, 0.7)).coerceAtLeast(0.1)
        }
        val probJumlahSintetis = if (sembunyikanJumlah) {
            null
        } else {
            val mentah = List(DeteksiDto.PANJANG_PROB_JUMLAH) { kelas ->
                if (kelas == perkiraan) 0.7 else 0.1
            }
            mentah
        }
        data += Deteksi(
            id = idBerikut++,
            createdAt = waktu,
            terisi = perkiraan > 0,
            jumlahOrang = if (sembunyikanJumlah) null else perkiraan,
            confidence = (850 + acak.nextInt(146)) / 10.0, // 85.0 – 99.5 %
            rssi = -(50 + acak.nextInt(31)), // -50 … -80 dBm
            rateHz = 10.0,
            statusSinyal = StatusSinyal.OK,
            versiModel = VERSI_MODEL_DEMO,
            mode = ModeDeteksi.SINTETIS,
            deviceId = ID_PERANGKAT,
            profilAmp = profilAmpSintetis,
            profilVar = profilVarSintetis,
            probJumlah = probJumlahSintetis,
        )
    }

    companion object {
        const val ID_PERANGKAT = "esp32-demo-01"
        const val VERSI_MODEL_DEMO = "demo-v1"
        private val LAMA_RIWAYAT: Duration = Duration.ofDays(2)
        private val JARAK_RIWAYAT: Duration = Duration.ofMinutes(10)

        /** Langkah acak: 60 % tetap, 20 % naik, 20 % turun, dibatasi 0–3 orang. */
        internal fun jumlahBerikut(sebelumnya: Int, acak: Random): Int {
            val angka = acak.nextInt(100)
            val hasil = when {
                angka < 60 -> sebelumnya
                angka < 80 -> sebelumnya + 1
                else -> sebelumnya - 1
            }
            return hasil.coerceIn(0, Aturan.MAKS_ORANG)
        }
    }
}
