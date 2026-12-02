package com.wifisense.app.ui.beranda

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wifisense.app.data.Aturan
import com.wifisense.app.data.Deteksi
import com.wifisense.app.ui.UiState
import com.wifisense.app.ui.komponen.BentukKartu
import com.wifisense.app.ui.komponen.ChipStatus
import com.wifisense.app.ui.komponen.GrafikGaris
import com.wifisense.app.ui.komponen.IndikatorOnline
import com.wifisense.app.ui.komponen.JudulHeader
import com.wifisense.app.ui.komponen.KartuPutih
import com.wifisense.app.ui.komponen.KerangkaLayar
import com.wifisense.app.ui.komponen.LogoRumah
import com.wifisense.app.ui.komponen.TampilanMemuat
import com.wifisense.app.ui.komponen.TampilanPesan
import com.wifisense.app.ui.theme.Warna
import com.wifisense.app.ui.theme.WiFiSenseTheme
import java.time.Instant
import java.util.Locale

/** Layar Beranda yang terhubung ke [BerandaViewModel]. */
@Composable
fun BerandaScreen(viewModel: BerandaViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    BerandaKonten(state = state, onCobaLagi = viewModel::cobaLagi)
}

/** Isi layar Beranda tanpa ViewModel (dipakai juga oleh @Preview). */
@Composable
fun BerandaKonten(state: BerandaUiState, onCobaLagi: () -> Unit) {
    KerangkaLayar(
        header = {
            Spacer(Modifier.width(8.dp))
            LogoRumah()
            Spacer(Modifier.width(14.dp))
            JudulHeader("WiFiSENSE", Modifier.weight(1f))
            IndikatorOnline(online = state.online, modifier = Modifier.padding(end = 8.dp))
        },
    ) {
        when (val konten = state.konten) {
            UiState.Memuat -> TampilanMemuat()
            UiState.Kosong -> TampilanPesan(
                ikon = Icons.Outlined.HourglassEmpty,
                judul = "Belum ada data",
                pesan = "Menunggu data deteksi pertama dari ESP32…",
                modifier = Modifier.align(Alignment.Center),
            )
            is UiState.Gagal -> TampilanPesan(
                ikon = Icons.Outlined.CloudOff,
                judul = "Gagal memuat data",
                pesan = konten.pesan,
                modifier = Modifier.align(Alignment.Center),
                teksTombol = "Coba Lagi",
                onTombol = onCobaLagi,
            )
            is UiState.Berhasil -> IsiBeranda(konten.data)
        }
    }
}

@Composable
private fun IsiBeranda(data: DataBeranda) {
    val terbaru = data.terbaru
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        KartuJumlahOrang(terbaru.jumlahOrang)
        Row(
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            KartuKecil(
                ikon = Icons.Filled.SignalCellularAlt,
                warnaIkon = Warna.BiruIkon,
                judul = "Kekuatan Sinyal",
                nilai = "${terbaru.rssi} dBm",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
            KartuKecil(
                ikon = Icons.Filled.VerifiedUser,
                warnaIkon = Warna.HijauTua,
                judul = "Confidence",
                nilai = String.format(Locale.ROOT, "%.1f%%", terbaru.confidence),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
        }
        KartuPutih(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.ShowChart, contentDescription = null, tint = Warna.BiruIkon)
                Spacer(Modifier.width(10.dp))
                Text("Grafik Jumlah Orang", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
            Spacer(Modifier.height(12.dp))
            GrafikGaris(nilai = data.grafik, nilaiMaks = Aturan.MAKS_ORANG)
        }
    }
}

@Composable
private fun KartuJumlahOrang(jumlah: Int) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(BentukKartu)
            .background(Warna.BiruMuda.copy(alpha = 0.7f))
            .padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.Groups, contentDescription = null, tint = Warna.BiruIkon, modifier = Modifier.size(80.dp))
        Text("$jumlah", fontSize = 80.sp, lineHeight = 84.sp, fontWeight = FontWeight.ExtraBold, color = Warna.TeksUtama)
        Text("Orang Terdeteksi", fontSize = 22.sp, fontWeight = FontWeight.Medium, color = Warna.TeksUtama)
        Spacer(Modifier.height(12.dp))
        ChipStatus(teks = "Ruangan ${Aturan.statusRuangan(jumlah)}", ikon = Icons.Filled.Groups)
    }
}

@Composable
private fun KartuKecil(ikon: ImageVector, warnaIkon: Color, judul: String, nilai: String, modifier: Modifier = Modifier) {
    KartuPutih(modifier) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(ikon, contentDescription = null, tint = warnaIkon, modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(6.dp))
            Text(judul, fontSize = 15.sp, color = Warna.TeksUtama)
            Text(nilai, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Warna.TeksUtama)
        }
    }
}

// ---------------------------------------------------------------- Preview

private val contohDeteksi = Deteksi(1, Instant.parse("2026-12-01T02:35:00Z"), 2, 96.5, -68, "esp32-room-01")

@Preview(showBackground = true, heightDp = 800)
@Composable
private fun PreviewBeranda() {
    WiFiSenseTheme {
        BerandaKonten(
            state = BerandaUiState(
                konten = UiState.Berhasil(DataBeranda(contohDeteksi, listOf(0, 1, 2, 2, 3, 2, 2))),
                online = true,
            ),
            onCobaLagi = {},
        )
    }
}

@Preview(showBackground = true, heightDp = 500)
@Composable
private fun PreviewBerandaGagal() {
    WiFiSenseTheme {
        BerandaKonten(
            state = BerandaUiState(konten = UiState.Gagal("Tidak dapat terhubung ke server.")),
            onCobaLagi = {},
        )
    }
}
