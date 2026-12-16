package com.wifisense.app.ui.pengaturan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wifisense.app.R
import com.wifisense.app.data.Aturan
import com.wifisense.app.data.ModeDeteksi
import com.wifisense.app.ui.UiState
import com.wifisense.app.ui.komponen.JudulHeader
import com.wifisense.app.ui.komponen.KartuPutih
import com.wifisense.app.ui.komponen.KerangkaLayar
import com.wifisense.app.ui.theme.Warna
import com.wifisense.app.ui.theme.WiFiSenseTheme
import java.time.Instant
import java.time.ZoneId

/** Layar Pengaturan yang terhubung ke [PengaturanViewModel]. */
@Composable
fun PengaturanScreen(viewModel: PengaturanViewModel, versiAplikasi: String) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Cek koneksi setiap kali layar dibuka.
    LaunchedEffect(Unit) { viewModel.tesKoneksi() }
    PengaturanKonten(
        state = state,
        versiAplikasi = versiAplikasi,
        onTesKoneksi = viewModel::tesKoneksi,
        onUbahNotifikasi = viewModel::ubahNotifikasiAktif,
    )
}

/** Isi layar Pengaturan tanpa ViewModel (dipakai juga oleh @Preview). */
@Composable
fun PengaturanKonten(
    state: PengaturanUiState,
    versiAplikasi: String,
    onTesKoneksi: () -> Unit,
    onUbahNotifikasi: (Boolean) -> Unit = {},
    zona: ZoneId = ZoneId.systemDefault(),
) {
    KerangkaLayar(
        header = {
            Spacer(Modifier.width(12.dp))
            JudulHeader("Pengaturan")
        },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            KartuStatusKoneksi(state.status)
            KartuNotifikasi(aktif = state.notifikasiAktif, onUbah = onUbahNotifikasi)
            KartuPerangkat(state.perangkat, zona)
            TombolTes(state.sedangTes, onTesKoneksi)
            state.hasilTes?.let {
                Text(
                    it,
                    color = if (state.perangkat is UiState.Gagal) Warna.Merah else Warna.HijauTua,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            KartuTentang(versiAplikasi)
        }
    }
}

@Composable
private fun KartuStatusKoneksi(status: StatusKoneksi) {
    val (ikon, warna, judul, keterangan) = when (status) {
        StatusKoneksi.MEMERIKSA -> Info4(Icons.Outlined.Sync, Warna.Abu, "Memeriksa koneksi…", "Mohon tunggu sebentar.")
        StatusKoneksi.TERHUBUNG -> Info4(Icons.Outlined.CloudDone, Warna.HijauTua, "Terhubung ke Supabase", "Data dibaca dari tabel deteksi.")
        StatusKoneksi.MODE_DEMO -> Info4(
            Icons.Outlined.Science,
            Warna.BiruIkon,
            "Mode Simulasi",
            "Data simulasi aktif hanya untuk pengujian terisolasi.",
        )
        StatusKoneksi.TERPUTUS -> Info4(Icons.Outlined.CloudOff, Warna.Merah, "Terputus", "Tidak dapat terhubung ke Supabase.")
    }
    KartuPutih(Modifier.fillMaxWidth()) {
        JudulKartu("Status Koneksi")
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(ikon, contentDescription = null, tint = warna, modifier = Modifier.size(32.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(judul, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = warna)
                Text(keterangan, fontSize = 13.sp, color = Warna.TeksSekunder)
            }
        }
    }
}

private data class Info4(val ikon: ImageVector, val warna: Color, val judul: String, val keterangan: String)

@Composable
private fun KartuNotifikasi(aktif: Boolean, onUbah: (Boolean) -> Unit) {
    KartuPutih(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Notifications, contentDescription = null, tint = Warna.BiruIkon)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                JudulKartu("Notifikasi")
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Pemberitahuan saat tersambung ke Realtime dan saat status ruangan berubah menjadi terisi.",
                    fontSize = 12.sp,
                    color = Warna.TeksSekunder,
                )
            }
            Spacer(Modifier.width(10.dp))
            Switch(checked = aktif, onCheckedChange = onUbah)
        }
    }
}

@Composable
private fun KartuPerangkat(perangkat: UiState<InfoPerangkat>, zona: ZoneId) {
    val id: String
    val versiModel: String
    val mode: String
    val laju: String
    val waktu: String
    when (perangkat) {
        UiState.Memuat -> {
            id = "…"
            versiModel = "…"
            mode = "…"
            laju = "…"
            waktu = "…"
        }
        UiState.Kosong -> {
            id = "-"
            versiModel = "-"
            mode = "-"
            laju = "-"
            waktu = "Belum ada data"
        }
        is UiState.Gagal -> {
            id = "-"
            versiModel = "-"
            mode = "-"
            laju = "-"
            waktu = "Tidak diketahui"
        }
        is UiState.Berhasil -> {
            id = perangkat.data.idEsp32
            versiModel = perangkat.data.versiModel
            mode = Aturan.labelMode(perangkat.data.mode)
            laju = Aturan.formatRateHz(perangkat.data.rateHz)
            waktu = Aturan.formatWaktu(perangkat.data.waktuTerakhir, zona)
        }
    }
    KartuPutih(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Memory, contentDescription = null, tint = Warna.BiruIkon)
            Spacer(Modifier.width(8.dp))
            JudulKartu("Info Perangkat")
        }
        Spacer(Modifier.height(8.dp))
        BarisInfo("ID ESP32", id)
        HorizontalDivider(color = Warna.Garis)
        BarisInfo("Versi Model", versiModel)
        HorizontalDivider(color = Warna.Garis)
        BarisInfo("Mode", mode)
        HorizontalDivider(color = Warna.Garis)
        BarisInfo("Laju Data", laju)
        HorizontalDivider(color = Warna.Garis)
        BarisInfo("Pembaruan terakhir", waktu)
    }
}

@Composable
private fun TombolTes(sedangTes: Boolean, onTes: () -> Unit) {
    Button(
        onClick = onTes,
        enabled = !sedangTes,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Warna.Biru),
    ) {
        if (sedangTes) {
            CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
            Text("Menguji…")
        } else {
            Text("Tes Koneksi")
        }
    }
}

@Composable
private fun KartuTentang(versiAplikasi: String) {
    val uriHandler = LocalUriHandler.current
    val urlKodeSumber = stringResource(R.string.tentang_url_kode_sumber)

    KartuPutih(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Info, contentDescription = null, tint = Warna.BiruIkon)
            Spacer(Modifier.width(8.dp))
            JudulKartu(stringResource(R.string.tentang_judul))
        }
        Spacer(Modifier.height(8.dp))
        BarisInfo(
            stringResource(R.string.tentang_label_nama),
            stringResource(R.string.tentang_nilai_nama),
        )
        HorizontalDivider(color = Warna.Garis)
        BarisInfo(stringResource(R.string.tentang_label_versi), versiAplikasi)
        HorizontalDivider(color = Warna.Garis)
        BarisInfo(
            stringResource(R.string.tentang_label_lisensi),
            stringResource(R.string.tentang_nilai_lisensi),
        )
        HorizontalDivider(color = Warna.Garis)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.tentang_label_kode_sumber),
                fontSize = 14.sp,
                color = Warna.TeksSekunder,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.tentang_teks_kode_sumber),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Warna.Biru,
                textDecoration = TextDecoration.Underline,
                textAlign = TextAlign.End,
                modifier = Modifier
                    .clickable { uriHandler.openUri(urlKodeSumber) }
                    .semantics { role = Role.Button },
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.tentang_paragraf_1),
            fontSize = 13.sp,
            color = Warna.TeksSekunder,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.tentang_paragraf_2),
            fontSize = 13.sp,
            color = Warna.TeksSekunder,
        )
    }
}

@Composable
private fun JudulKartu(teks: String) {
    Text(teks, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Warna.TeksUtama)
}

@Composable
private fun BarisInfo(label: String, nilai: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 14.sp, color = Warna.TeksSekunder, modifier = Modifier.weight(1f))
        Text(nilai, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Warna.TeksUtama, textAlign = TextAlign.End)
    }
}

// ---------------------------------------------------------------- Preview

@Preview(showBackground = true, heightDp = 800)
@Composable
private fun PreviewPengaturan() {
    WiFiSenseTheme {
        PengaturanKonten(
            state = PengaturanUiState(
                status = StatusKoneksi.TERHUBUNG,
                perangkat = UiState.Berhasil(
                    InfoPerangkat(
                        idEsp32 = "esp32-room-01",
                        versiModel = "v0.1-dev",
                        mode = ModeDeteksi.REPLAY,
                        rateHz = 10.0,
                        waktuTerakhir = Instant.parse("2026-12-01T02:35:00Z"),
                    ),
                ),
                hasilTes = "Koneksi berhasil.",
            ),
            versiAplikasi = "1.2.0",
            onTesKoneksi = {},
            zona = ZoneId.of("Asia/Jakarta"),
        )
    }
}

@Preview(showBackground = true, heightDp = 800)
@Composable
private fun PreviewPengaturanTerputus() {
    WiFiSenseTheme {
        PengaturanKonten(
            state = PengaturanUiState(
                status = StatusKoneksi.TERPUTUS,
                perangkat = UiState.Gagal("Tidak dapat terhubung ke server."),
                hasilTes = "Koneksi gagal: Tidak dapat terhubung ke server.",
            ),
            versiAplikasi = "1.2.0",
            onTesKoneksi = {},
        )
    }
}
