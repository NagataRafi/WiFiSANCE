package com.wifisense.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class DeteksiDtoTest {

    @Test
    fun keModel_membacaFormatWaktuSupabase() {
        val dto = DeteksiDto(7, "2026-12-01T02:35:00.123456+00:00", 2, 96.5, -68, "esp32-room-01")
        val model = dto.keModel()!!
        assertEquals(Instant.parse("2026-12-01T02:35:00.123456Z"), model.createdAt)
        assertEquals(2, model.jumlahOrang)
        assertEquals(96.5, model.confidence, 0.0)
        assertEquals(-68, model.rssi)
        assertEquals("esp32-room-01", model.deviceId)
    }

    @Test
    fun keModel_merapikanNilaiDiLuarRentangDanNull() {
        val model = DeteksiDto(1, "2026-12-01T02:35:00Z", jumlahOrang = 9, confidence = 150.0, rssi = null, deviceId = " ").keModel()!!
        assertEquals(Aturan.MAKS_ORANG, model.jumlahOrang)
        assertEquals(100.0, model.confidence, 0.0)
        assertEquals(0, model.rssi)
        assertEquals("-", model.deviceId)

        val negatif = DeteksiDto(2, "2026-12-01T02:35:00Z", jumlahOrang = -1, confidence = Double.NaN).keModel()!!
        assertEquals(0, negatif.jumlahOrang)
        assertEquals(0.0, negatif.confidence, 0.0)
    }

    @Test
    fun keModel_waktuRusakMenghasilkanNull() {
        assertNull(DeteksiDto(1, "bukan-tanggal").keModel())
    }
}
