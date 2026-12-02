package com.wifisense.app.data

import com.wifisense.app.deteksi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class AturanTest {

    private val jakarta = ZoneId.of("Asia/Jakarta")

    // ---- Format tanggal
    @Test
    fun formatWaktu_sesuaiContohMockup() {
        assertEquals("01 Des 2026 • 09:35", Aturan.formatWaktu(Instant.parse("2026-12-01T02:35:00Z"), jakarta))
    }

    @Test
    fun formatWaktu_memakaiNamaBulanIndonesiaDanNolDiDepan() {
        assertEquals("05 Mei 2026 • 07:04", Aturan.formatWaktu(Instant.parse("2026-05-05T00:04:59Z"), jakarta))
        assertEquals("17 Agu 2026 • 00:00", Aturan.formatWaktu(Instant.parse("2026-08-16T17:00:00Z"), jakarta))
    }

    @Test
    fun formatTanggal() {
        assertEquals("01 Des 2026", Aturan.formatTanggal(LocalDate.of(2026, 12, 1)))
    }

    // ---- Status Terisi / Kosong
    @Test
    fun statusRuangan_kosongHanyaJikaNol() {
        assertEquals("Kosong", Aturan.statusRuangan(0))
        assertEquals("Terisi", Aturan.statusRuangan(1))
        assertEquals("Terisi", Aturan.statusRuangan(3))
        assertFalse(Aturan.ruanganTerisi(0))
        assertTrue(Aturan.ruanganTerisi(2))
    }

    // ---- Status Online / Offline
    @Test
    fun esp32Online_kurangDari30Detik() {
        val terakhir = Instant.parse("2026-12-01T02:35:00Z")
        assertTrue(Aturan.esp32Online(terakhir, terakhir))
        assertTrue(Aturan.esp32Online(terakhir, terakhir.plusSeconds(29)))
        assertFalse(Aturan.esp32Online(terakhir, terakhir.plusSeconds(30)))
        assertFalse(Aturan.esp32Online(terakhir, terakhir.plusSeconds(3600)))
    }

    @Test
    fun esp32Online_tanpaDataBerartiOffline() {
        assertFalse(Aturan.esp32Online(null, Instant.now()))
    }

    // ---- Filter tanggal Riwayat
    @Test
    fun rentangHari_mengikutiZonaWaktu() {
        val (awal, akhir) = Aturan.rentangHari(LocalDate.of(2026, 12, 1), jakarta)
        assertEquals(Instant.parse("2026-11-30T17:00:00Z"), awal)
        assertEquals(Instant.parse("2026-12-01T17:00:00Z"), akhir)
    }

    @Test
    fun saringPerTanggal_hanyaTanggalDipilihDanTerbaruDiAtas() {
        val data = listOf(
            deteksi(1, "2026-11-30T16:59:59Z"), // 30 Nov 23:59 WIB
            deteksi(2, "2026-11-30T17:00:00Z"), // 01 Des 00:00 WIB
            deteksi(3, "2026-12-01T02:35:00Z"), // 01 Des 09:35 WIB
            deteksi(4, "2026-12-01T17:00:00Z"), // 02 Des 00:00 WIB
        )
        val hasil = Aturan.saringPerTanggal(data, LocalDate.of(2026, 12, 1), jakarta)
        assertEquals(listOf(3L, 2L), hasil.map { it.id })
    }

    @Test
    fun saringPerTanggal_nullBerartiSemua() {
        val data = listOf(deteksi(1, "2026-11-01T00:00:00Z"), deteksi(2, "2026-12-01T00:00:00Z"))
        assertEquals(listOf(2L, 1L), Aturan.saringPerTanggal(data, null, jakarta).map { it.id })
    }

    @Test
    fun saringPerTanggal_dataKosongTidakError() {
        assertTrue(Aturan.saringPerTanggal(emptyList(), LocalDate.of(2026, 12, 1), jakarta).isEmpty())
    }
}
