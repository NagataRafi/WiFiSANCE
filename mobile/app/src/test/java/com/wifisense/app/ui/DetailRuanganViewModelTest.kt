package com.wifisense.app.ui

import androidx.lifecycle.viewModelScope
import com.wifisense.app.AturanDispatcherMain
import com.wifisense.app.RepositoryPalsu
import com.wifisense.app.data.StatusSinyal
import com.wifisense.app.data.StatusTampilan
import com.wifisense.app.deteksi
import com.wifisense.app.ui.detail.DetailRuanganViewModel
import com.wifisense.app.ui.detail.LapisanHeatmap
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.Instant
import javax.xml.parsers.DocumentBuilderFactory

@OptIn(ExperimentalCoroutinesApi::class)
class DetailRuanganViewModelTest {

    @get:Rule
    val main = AturanDispatcherMain()

    private var sekarang = Instant.parse("2026-12-16T12:00:05Z")
    private val dibuat = mutableListOf<DetailRuanganViewModel>()

    private fun buatVm(repo: RepositoryPalsu) =
        DetailRuanganViewModel(repo, jam = { sekarang }).also { dibuat += it }

    private fun tes(blok: suspend TestScope.() -> Unit) = runTest(main.dispatcher) {
        try {
            blok()
        } finally {
            dibuat.forEach { it.viewModelScope.cancel() }
        }
    }

    @Test
    fun jumlahOrangNull_menampilkanTeksBelumDapatDiperkirakan() = tes {
        val profil = List(56) { 10.0 }
        val awal = deteksi(1, "2026-12-16T12:00:00Z", jumlah = null, terisi = true, profilAmp = profil)
        val vm = buatVm(RepositoryPalsu(listOf(awal)))
        vm.buka("esp32-test", awal)
        runCurrent()

        val st = vm.state.value
        assertTrue(st.judulJumlahOrang.contains("belum dapat diperkirakan", ignoreCase = true))
        assertEquals("Model saat ini hanya membedakan ada atau tidaknya orang", st.subjudulJumlahOrang)
        assertNull(st.terbaru?.jumlahOrang)
        assertTrue(st.adaProfilUntukHeatmap)
        vm.tutup()
    }

    @Test
    fun jumlahOrangNonNull_menampilkanPerkiraanEksperimental() = tes {
        val profil = List(56) { 15.0 }
        val prob = listOf(0.05, 0.15, 0.70, 0.10)
        val awal = deteksi(
            1,
            "2026-12-16T12:00:00Z",
            jumlah = 2,
            terisi = true,
            profilAmp = profil,
            probJumlah = prob,
        )
        val vm = buatVm(RepositoryPalsu(listOf(awal)))
        vm.buka("esp32-test", awal)
        runCurrent()

        val st = vm.state.value
        assertEquals("Perkiraan eksperimental", st.judulJumlahOrang)
        assertEquals("Model jumlah orang belum tervalidasi", st.subjudulJumlahOrang)
        assertEquals(2, st.terbaru?.jumlahOrang)
        assertEquals(prob, st.terbaru?.probJumlah)
        vm.tutup()
    }

    @Test
    fun buffer60Kolom_menyisakanYangTerbaruDanMempertahankanKolomTanpaProfil() = tes {
        val base = Instant.parse("2026-12-16T11:57:00Z")
        val daftar = (1..75).map { idx ->
            val waktu = base.plusSeconds(idx * 2L).toString()
            val tanpaProfil = (idx == 70)
            deteksi(
                id = idx.toLong(),
                waktu = waktu,
                jumlah = null,
                terisi = true,
                statusSinyal = if (tanpaProfil) StatusSinyal.GAP else StatusSinyal.OK,
                profilAmp = if (tanpaProfil) null else List(56) { idx.toDouble() },
                profilVar = if (tanpaProfil) null else List(56) { 1.0 },
            )
        }
        sekarang = base.plusSeconds(152L)
        val vm = buatVm(RepositoryPalsu(daftar))
        vm.buka("esp32-test")
        runCurrent()

        val st = vm.state.value
        assertEquals(60, st.bufferKolom.size)
        // Tersisa ID 16..75 (60 kolom terbaru, terlama di indeks 0, terbaru di indeks 59)
        assertEquals(16L, st.bufferKolom.first().id)
        assertEquals(75L, st.bufferKolom.last().id)

        // Kolom ID 70 (indeks 54) tidak punya profil -> tetap ada sebagai null di kolomProfilLapisan
        val kolom = st.kolomProfilLapisan
        assertEquals(60, kolom.size)
        assertNull(kolom[70 - 16])

        // Tambah 1 data Realtime baru (ID 76) -> ID 16 tergeser keluar, tersisa 17..76
        val baru = deteksi(
            id = 76L,
            waktu = base.plusSeconds(152L).toString(),
            jumlah = null,
            terisi = true,
            profilAmp = List(56) { 76.0 },
            profilVar = List(56) { 2.0 },
        )
        vm.tambahSampel(baru)
        assertEquals(60, vm.state.value.bufferKolom.size)
        assertEquals(17L, vm.state.value.bufferKolom.first().id)
        assertEquals(76L, vm.state.value.bufferKolom.last().id)

        // Ganti lapisan ke Variasi -> membaca profilVar
        vm.pilihLapisan(LapisanHeatmap.VARIASI)
        assertEquals(2.0, vm.state.value.kolomProfilLapisan.last()!![0], 0.0)
        vm.tutup()
    }

    @Test
    fun offlineAtauTanpaProfil_tidakMenampilkanHeatmap() = tes {
        val profil = List(56) { 12.0 }
        val dataLama = deteksi(
            id = 1L,
            waktu = "2026-12-16T11:59:40Z", // 25 detik sebelum sekarang -> OFFLINE
            jumlah = null,
            terisi = false,
            profilAmp = profil,
        )
        val vmOffline = buatVm(RepositoryPalsu(listOf(dataLama)))
        vmOffline.buka("esp32-test", dataLama)
        runCurrent()
        assertEquals(StatusTampilan.OFFLINE, vmOffline.state.value.statusTampilan)
        assertFalse(vmOffline.state.value.adaProfilUntukHeatmap)
        vmOffline.tutup()

        val onlineTanpaProfil = deteksi(
            id = 2L,
            waktu = "2026-12-16T12:00:02Z",
            jumlah = null,
            terisi = true,
            profilAmp = null,
            profilVar = null,
        )
        val vmNoProf = buatVm(RepositoryPalsu(listOf(onlineTanpaProfil)))
        vmNoProf.buka("esp32-test", onlineTanpaProfil)
        runCurrent()
        assertEquals(StatusTampilan.LIVE, vmNoProf.state.value.statusTampilan)
        assertFalse(vmNoProf.state.value.adaProfilUntukHeatmap)
        vmNoProf.tutup()
    }

    @Test
    fun infoHeatmap_dapatDibukaDanDitutupKembali() = tes {
        val profil = List(56) { 10.0 }
        val awal = deteksi(1, "2026-12-16T12:00:00Z", jumlah = null, terisi = true, profilAmp = profil)
        val vm = buatVm(RepositoryPalsu(listOf(awal)))
        vm.buka("esp32-test", awal)
        runCurrent()

        assertFalse(vm.state.value.tampilkanInfoHeatmap)

        vm.bukaInfoHeatmap()
        assertTrue(vm.state.value.tampilkanInfoHeatmap)

        vm.tutupInfoHeatmap()
        assertFalse(vm.state.value.tampilkanInfoHeatmap)

        // Jika sheet ditutup saat dialog terbuka, state dialog ikut direset
        vm.bukaInfoHeatmap()
        assertTrue(vm.state.value.tampilkanInfoHeatmap)
        vm.tutup()
        assertFalse(vm.state.value.tampilkanInfoHeatmap)
    }

    @Test
    fun resourceStringsDialogHeatmap_memuatTeksPenjelasanLengkap() {
        val kandidat = listOf(
            File("src/main/res/values/strings.xml"),
            File("app/src/main/res/values/strings.xml"),
        ).first { it.isFile }

        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(kandidat)
        val nodes = doc.getElementsByTagName("string")
        val map = HashMap<String, String>()
        for (i in 0 until nodes.length) {
            val el = nodes.item(i)
            val nama = el.attributes.getNamedItem("name").nodeValue
            map[nama] = el.textContent
        }

        assertEquals("Informasi cara membaca heatmap sinyal CSI", map["heatmap_info_content_description"])
        assertEquals("Cara Membaca Heatmap CSI", map["heatmap_info_dialog_judul"])
        assertEquals("Mengerti", map["heatmap_info_tombol_tutup"])
        assertEquals("Data yang Dihitung", map["heatmap_info_label_data"])
        assertTrue(map["heatmap_info_isi_data"]?.contains("2,5 detik") == true)
        assertEquals("Lapisan Amplitudo", map["heatmap_info_label_amplitudo"])
        assertTrue(map["heatmap_info_isi_amplitudo"]?.contains("mean") == true)
        assertEquals("Lapisan Variasi", map["heatmap_info_label_variasi"])
        assertTrue(map["heatmap_info_isi_variasi"]?.contains("Simpangan baku") == true)
        assertEquals("Skala Warna & Celah", map["heatmap_info_label_skala"])
        assertTrue(map["heatmap_info_isi_skala"]?.contains("persentil ke-5 hingga ke-95") == true)
    }
}
