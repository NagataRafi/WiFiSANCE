package com.wifisense.app.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class DemoRepositoryTest {

    private var sekarang = Instant.parse("2026-12-01T02:35:00Z")
    private val repo = DemoRepository(jam = { sekarang }, acak = Random(42))

    @Test
    fun dataDemo_selaluDalamRentangDanMemilikiJumlahNull() = runTest {
        val semua = repo.ambilRiwayat(null, null, Int.MAX_VALUE)
        assertTrue(semua.size > 100)
        assertTrue(
            semua.all {
                (it.jumlahOrang == null || it.jumlahOrang in 0..3) &&
                    it.confidence != null &&
                    it.confidence!! in 0.0..100.0 &&
                    it.rssi != null &&
                    it.rssi in -80..-50 &&
                    it.profilAmp?.size == DeteksiDto.PANJANG_PROFIL &&
                    it.profilVar?.size == DeteksiDto.PANJANG_PROFIL &&
                    it.mode == ModeDeteksi.SINTETIS
            },
        )
        assertTrue(semua.any { it.jumlahOrang == null })
        assertTrue(semua.any { it.jumlahOrang != null })
        assertEquals(sekarang, semua.first().createdAt) // terbaru di atas dan langsung "Online"
    }

    @Test
    fun dataBaruMunculSetiap3Detik() = runTest {
        val awal = repo.ambilTerbaru(1).first()
        sekarang = sekarang.plusSeconds(9)
        val baru = repo.ambilTerbaru(3)
        assertEquals(listOf(9L, 6L, 3L).map { awal.createdAt.plusSeconds(it) }, baru.map { it.createdAt })
    }

    @Test
    fun aliranBaru_mengirimDataBaruSetiap3Detik() = runTest {
        val awal = repo.ambilTerbaru(1).first()
        val diterima = mutableListOf<Deteksi>()
        backgroundScope.launch { repo.aliranBaru().collect { diterima += it } }
        runCurrent()
        assertTrue(diterima.isEmpty())

        sekarang = sekarang.plusSeconds(3)
        advanceTimeBy(3_001)
        assertEquals(1, diterima.size)
        assertTrue(diterima.single().id > awal.id)
    }

    @Test
    fun jumlahBerikut_tidakPernahKeluarRentang() {
        val acak = Random(1)
        var n = 0
        repeat(1_000) {
            n = DemoRepository.jumlahBerikut(n, acak)
            assertTrue(n in 0..Aturan.MAKS_ORANG)
        }
    }
}
