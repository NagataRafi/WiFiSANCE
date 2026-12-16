package com.wifisense.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class DeteksiDtoTest {

    @Test
    fun keModel_membacaFormatWaktuDanSemuaFieldSupabase() {
        val dto = DeteksiDto(
            id = 7,
            createdAt = "2026-12-01T02:35:00.123456+00:00",
            occupied = true,
            jumlahOrang = 2,
            confidence = 96.5,
            rssi = -68,
            rateHz = 12.5,
            signalStatus = "ok",
            modelVersion = "v1.0.0",
            mode = "replay",
            deviceId = "esp32-room-01",
        )
        val model = dto.keModel()!!
        assertEquals(Instant.parse("2026-12-01T02:35:00.123456Z"), model.createdAt)
        assertTrue(model.terisi)
        assertEquals(2, model.jumlahOrang)
        assertEquals(96.5, model.confidence!!, 0.0)
        assertEquals(-68, model.rssi!!)
        assertEquals(12.5, model.rateHz!!, 0.0)
        assertEquals(StatusSinyal.OK, model.statusSinyal)
        assertEquals("v1.0.0", model.versiModel)
        assertEquals(ModeDeteksi.REPLAY, model.mode)
        assertEquals("esp32-room-01", model.deviceId)
    }

    @Test
    fun keModel_jumlahOrangNullTetapNull() {
        val model = DeteksiDto(
            id = 10,
            createdAt = "2026-12-01T02:35:00Z",
            occupied = true,
            jumlahOrang = null,
            confidence = 80.0,
            signalStatus = "gap",
            modelVersion = "v0.2",
            mode = "synthetic",
        ).keModel()!!
        assertTrue(model.terisi)
        assertNull(model.jumlahOrang)
        assertEquals(StatusSinyal.GAP, model.statusSinyal)
        assertEquals(ModeDeteksi.SINTETIS, model.mode)

        val kosong = DeteksiDto(
            id = 11,
            createdAt = "2026-12-01T02:35:00Z",
            occupied = false,
            jumlahOrang = null,
        ).keModel()!!
        assertFalse(kosong.terisi)
        assertNull(kosong.jumlahOrang)
    }

    @Test
    fun keModel_enumTidakDikenalMenjadiTidakDiketahui() {
        val model = DeteksiDto(
            id = 12,
            createdAt = "2026-12-01T02:35:00Z",
            occupied = true,
            signalStatus = "weird_signal",
            mode = "experimental",
        ).keModel()!!
        assertEquals(StatusSinyal.TIDAK_DIKETAHUI, model.statusSinyal)
        assertEquals(ModeDeteksi.TIDAK_DIKETAHUI, model.mode)
    }

    @Test
    fun keModel_confidenceDiLuarRentangDibatasi() {
        val atas = DeteksiDto(
            id = 1,
            createdAt = "2026-12-01T02:35:00Z",
            occupied = true,
            jumlahOrang = 9,
            confidence = 150.0,
            rssi = null,
            deviceId = " ",
        ).keModel()!!
        assertEquals(9, atas.jumlahOrang)
        assertEquals(100.0, atas.confidence!!, 0.0)
        assertNull(atas.rssi)
        assertEquals("-", atas.deviceId)

        val bawah = DeteksiDto(
            id = 2,
            createdAt = "2026-12-01T02:35:00Z",
            occupied = false,
            jumlahOrang = -1,
            confidence = -15.0,
        ).keModel()!!
        assertEquals(0, bawah.jumlahOrang)
        assertEquals(0.0, bawah.confidence!!, 0.0)

        val nan = DeteksiDto(
            id = 3,
            createdAt = "2026-12-01T02:35:00Z",
            occupied = false,
            confidence = Double.NaN,
        ).keModel()!!
        assertNull(nan.confidence)

        val kosong = DeteksiDto(
            id = 4,
            createdAt = "2026-12-01T02:35:00Z",
            occupied = true,
            confidence = null,
        ).keModel()!!
        assertNull(kosong.confidence)
    }

    @Test
    fun keModel_validasiProfilDanProbJumlah() {
        val profilValid = List(56) { it * 0.5 }
        val varValid = List(56) { 1.25 }
        val probValid = listOf(0.1, 0.6, 0.2, 0.1)

        val valid = DeteksiDto(
            id = 20,
            createdAt = "2026-12-01T02:35:00Z",
            occupied = true,
            profilAmp = profilValid,
            profilVar = varValid,
            probJumlah = probValid,
        ).keModel()!!
        assertEquals(56, valid.profilAmp?.size)
        assertEquals(56, valid.profilVar?.size)
        assertEquals(probValid, valid.probJumlah)

        // Null tetap null
        val semuaNull = DeteksiDto(
            id = 21,
            createdAt = "2026-12-01T02:35:00Z",
            occupied = false,
        ).keModel()!!
        assertNull(semuaNull.profilAmp)
        assertNull(semuaNull.profilVar)
        assertNull(semuaNull.probJumlah)

        // Panjang salah -> null
        val panjangSalah = DeteksiDto(
            id = 22,
            createdAt = "2026-12-01T02:35:00Z",
            occupied = true,
            profilAmp = List(55) { 1.0 },
            profilVar = List(57) { 1.0 },
            probJumlah = listOf(0.5, 0.5, 0.0),
        ).keModel()!!
        assertNull(panjangSalah.profilAmp)
        assertNull(panjangSalah.profilVar)
        assertNull(panjangSalah.probJumlah)

        // Nilai tidak finit atau probJumlah di luar 0..1 -> null
        val tidakFinit = DeteksiDto(
            id = 23,
            createdAt = "2026-12-01T02:35:00Z",
            occupied = true,
            profilAmp = List(56) { if (it == 10) Double.NaN else 5.0 },
            profilVar = List(56) { if (it == 0) Double.POSITIVE_INFINITY else 1.0 },
            probJumlah = listOf(0.2, 1.2, 0.0, 0.0),
        ).keModel()!!
        assertNull(tidakFinit.profilAmp)
        assertNull(tidakFinit.profilVar)
        assertNull(tidakFinit.probJumlah)
    }

    @Test
    fun keModel_waktuRusakAtauOccupiedNullDibuang() {
        assertNull(DeteksiDto(1, "bukan-tanggal", occupied = true).keModel())
        assertNull(DeteksiDto(2, "2026-12-01T02:35:00Z", occupied = null).keModel())
    }
}
