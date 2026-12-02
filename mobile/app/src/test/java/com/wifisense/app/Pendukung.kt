package com.wifisense.app

import com.wifisense.app.data.Deteksi
import com.wifisense.app.data.DeteksiRepository
import com.wifisense.app.data.GagalMemuatException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.time.Instant

/** Mengganti Dispatchers.Main dengan dispatcher test agar viewModelScope bisa dikendalikan. */
@OptIn(ExperimentalCoroutinesApi::class)
class AturanDispatcherMain(val dispatcher: TestDispatcher = StandardTestDispatcher()) : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)
    override fun finished(description: Description) = Dispatchers.resetMain()
}

/** Repository palsu untuk test ViewModel. */
class RepositoryPalsu(
    var data: List<Deteksi> = emptyList(),
    override val modeDemo: Boolean = false,
) : DeteksiRepository {
    var error: String? = null
    val aliran = MutableSharedFlow<Deteksi>()
    var permintaanRiwayat: Pair<Instant?, Instant?>? = null
    var jumlahPanggilanTerbaru = 0

    override suspend fun ambilTerbaru(jumlah: Int): List<Deteksi> {
        jumlahPanggilanTerbaru++
        error?.let { throw GagalMemuatException(it) }
        return data.sortedByDescending { it.createdAt }.take(jumlah)
    }

    override suspend fun ambilRiwayat(dari: Instant?, sampai: Instant?, batas: Int): List<Deteksi> {
        error?.let { throw GagalMemuatException(it) }
        permintaanRiwayat = dari to sampai
        // Sengaja tidak diurutkan: ViewModel harus mengurutkan sendiri.
        return data.filter { (dari == null || !it.createdAt.isBefore(dari)) && (sampai == null || it.createdAt.isBefore(sampai)) }
    }

    override fun aliranBaru(): Flow<Deteksi> = aliran
}

fun deteksi(id: Long, waktu: String, jumlah: Int = 1, confidence: Double = 90.0, rssi: Int = -60) =
    Deteksi(id, Instant.parse(waktu), jumlah, confidence, rssi, "esp32-test")
