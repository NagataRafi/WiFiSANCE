package com.wifisense.app.ui

import com.wifisense.app.ui.detail.HeatmapCsiMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class HeatmapCsiMathTest {

    @Test
    fun persentil_menghitungLinearDanMengabaikanNilaiTidakFinit() {
        assertNull(HeatmapCsiMath.persentil(emptyList(), 50.0))
        assertNull(HeatmapCsiMath.persentil(listOf(Double.NaN, Double.POSITIVE_INFINITY), 50.0))

        val angka = (0..100).map { it.toDouble() } + listOf(Double.NaN)
        assertEquals(5.0, HeatmapCsiMath.persentil(angka, 5.0)!!, 1e-6)
        assertEquals(50.0, HeatmapCsiMath.persentil(angka, 50.0)!!, 1e-6)
        assertEquals(95.0, HeatmapCsiMath.persentil(angka, 95.0)!!, 1e-6)
        assertEquals(42.0, HeatmapCsiMath.persentil(listOf(42.0), 95.0)!!, 1e-6)
    }

    @Test
    fun rentangSkalaBuffer_memakaiPersentil5Dan95() {
        val kolom1 = (1..56).map { it.toDouble() }
        val kolom2 = List(56) { 10.0 }
        val rentang = HeatmapCsiMath.rentangSkalaBuffer(listOf(null, kolom1, kolom2))
        assertNotNull(rentang)
        val (minVal, maxVal) = rentang!!
        assertEquals(HeatmapCsiMath.persentil(kolom1 + kolom2, 5.0)!!, minVal, 1e-6)
        assertEquals(HeatmapCsiMath.persentil(kolom1 + kolom2, 95.0)!!, maxVal, 1e-6)

        assertNull(HeatmapCsiMath.rentangSkalaBuffer(listOf(null, null)))
    }

    @Test
    fun warnaHeatmap_memetakanNilaiDanAbuUntukNullAtauTidakFinit() {
        assertEquals(HeatmapCsiMath.WARNA_TANPA_PROFIL, HeatmapCsiMath.warnaHeatmap(null, 0.0, 10.0))
        assertEquals(HeatmapCsiMath.WARNA_TANPA_PROFIL, HeatmapCsiMath.warnaHeatmap(Double.NaN, 0.0, 10.0))

        // Batas bawah -> biru tua, tengah -> hijau, batas atas -> kuning
        assertEquals(HeatmapCsiMath.WARNA_BIRU_TUA, HeatmapCsiMath.warnaHeatmap(0.0, 0.0, 10.0))
        assertEquals(HeatmapCsiMath.WARNA_HIJAU, HeatmapCsiMath.warnaHeatmap(5.0, 0.0, 10.0))
        assertEquals(HeatmapCsiMath.WARNA_KUNING, HeatmapCsiMath.warnaHeatmap(10.0, 0.0, 10.0))

        // Di luar batas dibatasi ke ujung palet
        assertEquals(HeatmapCsiMath.WARNA_BIRU_TUA, HeatmapCsiMath.warnaHeatmap(-5.0, 0.0, 10.0))
        assertEquals(HeatmapCsiMath.WARNA_KUNING, HeatmapCsiMath.warnaHeatmap(25.0, 0.0, 10.0))
    }
}
