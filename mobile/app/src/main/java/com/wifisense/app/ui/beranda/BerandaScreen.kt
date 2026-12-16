package com.wifisense.app.ui.beranda

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wifisense.app.data.Aturan
import com.wifisense.app.data.Deteksi
import com.wifisense.app.data.ModeDeteksi
import com.wifisense.app.data.StatusKoneksiDatabase
import com.wifisense.app.data.StatusSinyal
import com.wifisense.app.data.StatusTampilan
import com.wifisense.app.ui.UiState
import com.wifisense.app.ui.detail.DetailRuanganSheet
import com.wifisense.app.ui.detail.DetailRuanganViewModel
import com.wifisense.app.ui.komponen.ChipStatus
import com.wifisense.app.ui.komponen.GrafikGaris
import com.wifisense.app.ui.komponen.IndikatorStatusTampilan
import com.wifisense.app.ui.komponen.JudulHeader
import com.wifisense.app.ui.komponen.KartuPutih
import com.wifisense.app.ui.komponen.KerangkaLayar
import com.wifisense.app.ui.komponen.LogoRumah
import com.wifisense.app.ui.komponen.TampilanMemuat
import com.wifisense.app.ui.komponen.TampilanPesan
import com.wifisense.app.ui.komponen.VisualisasiJumlahOrang
import com.wifisense.app.ui.theme.Warna
import com.wifisense.app.ui.theme.WiFiSenseTheme
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** Layar Beranda yang terhubung ke [BerandaViewModel] dan lifecycle aktif layar. */
@Composable
fun BerandaScreen(
    viewModel: BerandaViewModel,
    detailViewModel: DetailRuanganViewModel? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    var tampilkanDetail by rememberSaveable { mutableStateOf(false) }
    var sudahMintaIzinNotifikasi by rememberSaveable { mutableStateOf(false) }

    val launcherIzinNotifikasi = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        // Tidak memblokir penggunaan aplikasi jika izin notifikasi ditolak.
    }

    LaunchedEffect(Unit) {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !sudahMintaIzinNotifikasi &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            sudahMintaIzinNotifikasi = true
            launcherIzinNotifikasi.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.aktifkanRealtime()
                Lifecycle.Event.ON_STOP -> viewModel.nonaktifkanRealtime()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.nonaktifkanRealtime()
        }
    }

    BerandaKonten(
        state = state,
        onCobaLagi = viewModel::cobaLagi,
        onBukaDetail = {
            val berhasil = state.konten as? UiState.Berhasil
            if (berhasil != null) {
                tampilkanDetail = true
                detailViewModel?.buka(berhasil.data.terbaru.deviceId, berhasil.data.terbaru)
            }
        },
    )

    if (tampilkanDetail && detailViewModel != null) {
        val detailState by detailViewModel.state.collectAsStateWithLifecycle()
        DetailRuanganSheet(
            state = detailState,
            onPilihLapisan = detailViewModel::pilihLapisan,
            onBukaInfoHeatmap = detailViewModel::bukaInfoHeatmap,
            onTutupInfoHeatmap = detailViewModel::tutupInfoHeatmap,
            onTutup = {
                tampilkanDetail = false
                detailViewModel.tutup()
            },
        )
    }
}

/** Isi layar Beranda tanpa ViewModel (dipakai juga oleh @Preview). */
@Composable
fun BerandaKonten(
    state: BerandaUiState,
    onCobaLagi: () -> Unit,
    onBukaDetail: () -> Unit = {},
    zona: ZoneId = ZoneId.systemDefault(),
) {
    KerangkaLayar(
        header = {
            Spacer(Modifier.width(8.dp))
            LogoRumah()
            Spacer(Modifier.width(14.dp))
            JudulHeader("WiFiSENSE", Modifier.weight(1f))
            IndikatorStatusTampilan(status = state.statusTampilan, modifier = Modifier.padding(end = 8.dp))
        },
    ) {
        when (val konten = state.konten) {
            UiState.Memuat -> TampilanMemuat()
            UiState.Kosong -> TampilanPesan(
                ikon = Icons.Outlined.HourglassEmpty,
                judul = "Menunggu data deteksi",
                pesan = "Terhubung ke Supabase. Belum ada hasil deteksi yang diterima.",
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
            is UiState.Berhasil -> IsiBeranda(
                data = konten.data,
                statusTampilan = state.statusTampilan,
                statusDatabase = state.statusDatabase,
                pesanKoneksiDatabase = state.pesanKoneksiDatabase,
                onCobaLagi = onCobaLagi,
                onBukaDetail = onBukaDetail,
                zona = zona,
            )
        }
    }
}

@Composable
private fun IsiBeranda(
    data: DataBeranda,
    statusTampilan: StatusTampilan,
    statusDatabase: StatusKoneksiDatabase,
    pesanKoneksiDatabase: String?,
    onCobaLagi: () -> Unit,
    onBukaDetail: () -> Unit,
    zona: ZoneId,
) {
    val terbaru = data.terbaru
    val dataLama = statusTampilan == StatusTampilan.OFFLINE
    val alphaData = if (dataLama) 0.6f else 1f

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ChipSumberData(mode = terbaru.mode)
            Text(
                text = "Model: ${terbaru.versiModel}",
                fontSize = 12.sp,
                color = Warna.TeksSekunder,
            )
        }

        if (statusDatabase == StatusKoneksiDatabase.TERPUTUS) {
            BannerKoneksiTerputus(
                pesan = pesanKoneksiDatabase ?: "Koneksi Supabase terputus. Mencoba menghubungkan ulang…",
                onCobaLagi = onCobaLagi,
            )
        }

        if (statusTampilan == StatusTampilan.DIJEDA) {
            BannerSinyalDijeda()
        }

        VisualisasiJumlahOrang(
            jumlahOrang = terbaru.jumlahOrang,
            terisi = terbaru.terisi,
            dataLama = dataLama,
            onKlikStatusRuangan = onBukaDetail,
        )

        Text(
            text = "Model masih dalam tahap validasi.",
            fontSize = 12.sp,
            color = Warna.TeksSekunder,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .alpha(alphaData),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            KartuKecil(
                ikon = Icons.Filled.SignalCellularAlt,
                warnaIkon = Warna.BiruIkon,
                judul = "Kekuatan Sinyal",
                nilai = terbaru.rssi?.let { "$it dBm" } ?: "-",
                keterangan = if (dataLama) "Data terakhir" else null,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
            KartuKecil(
                ikon = Icons.Filled.Speed,
                warnaIkon = Warna.BiruIkon,
                judul = "Laju Data",
                nilai = Aturan.formatRateHz(terbaru.rateHz),
                keterangan = if (dataLama) "Data terakhir" else null,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
        }

        KartuKecil(
            ikon = Icons.Filled.VerifiedUser,
            warnaIkon = Warna.HijauTua,
            judul = "Probabilitas model",
            nilai = terbaru.confidence?.let { String.format(Locale.ROOT, "%.1f%%", it) } ?: "-",
            keterangan = if (dataLama) "Bukan akurasi • Data terakhir" else "Bukan akurasi",
            modifier = Modifier
                .fillMaxWidth()
                .alpha(alphaData),
        )

        KartuPutih(Modifier.fillMaxWidth()) {
            val judulGrafik = if (data.modeGrafik == ModeGrafik.JUMLAH_ORANG) {
                "Grafik Jumlah Orang"
            } else {
                "Status Ruangan"
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.ShowChart, contentDescription = null, tint = Warna.BiruIkon)
                Spacer(Modifier.width(10.dp))
                Text(judulGrafik, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
            Spacer(Modifier.height(12.dp))
            GrafikGaris(
                nilai = data.grafik,
                nilaiMaks = if (data.modeGrafik == ModeGrafik.JUMLAH_ORANG) {
                    maxOf(Aturan.MAKS_ORANG, data.grafik.maxOrNull() ?: 0)
                } else {
                    1
                },
            )
            if (data.modeGrafik == ModeGrafik.STATUS_RUANGAN) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "0 = kosong, 1 = ada orang",
                    fontSize = 12.sp,
                    color = Warna.TeksSekunder,
                )
            }
        }

        KartuInfoDeteksi(
            terbaru = terbaru,
            statusDatabase = statusDatabase,
            zona = zona,
        )
    }
}

@Composable
private fun ChipSumberData(mode: ModeDeteksi) {
    val (warnaLatar, warnaTeks) = when (mode) {
        ModeDeteksi.LIVE -> Warna.BiruMuda to Warna.BiruTua
        ModeDeteksi.REPLAY, ModeDeteksi.SINTETIS -> Warna.KuningMuda to Warna.Kuning
        ModeDeteksi.TIDAK_DIKETAHUI -> Warna.Garis to Warna.TeksSekunder
    }
    ChipStatus(
        teks = Aturan.labelMode(mode),
        warnaLatar = warnaLatar,
        warnaTeks = warnaTeks,
    )
}

@Composable
private fun BannerSinyalDijeda() {
    KartuPutih(Modifier.fillMaxWidth(), jarakDalam = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.PauseCircleOutline, contentDescription = null, tint = Warna.Kuning)
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Sinyal terputus, prediksi dijeda",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Warna.Kuning,
            )
        }
    }
}

@Composable
private fun BannerKoneksiTerputus(pesan: String, onCobaLagi: () -> Unit) {
    KartuPutih(Modifier.fillMaxWidth(), jarakDalam = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.CloudOff, contentDescription = null, tint = Warna.Merah)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Koneksi Supabase terputus", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Warna.Merah)
                Text(pesan, fontSize = 12.sp, color = Warna.TeksSekunder)
            }
            TextButton(onClick = onCobaLagi) { Text("Coba Lagi") }
        }
    }
}

@Composable
private fun KartuInfoDeteksi(
    terbaru: Deteksi,
    statusDatabase: StatusKoneksiDatabase,
    zona: ZoneId,
) {
    val labelDb = when (statusDatabase) {
        StatusKoneksiDatabase.MENGHUBUNGKAN -> "Menghubungkan…"
        StatusKoneksiDatabase.TERHUBUNG -> "Terhubung (Realtime)"
        StatusKoneksiDatabase.TERPUTUS -> "Terputus"
    }
    val warnaDb = when (statusDatabase) {
        StatusKoneksiDatabase.MENGHUBUNGKAN -> Warna.TeksSekunder
        StatusKoneksiDatabase.TERHUBUNG -> Warna.HijauTua
        StatusKoneksiDatabase.TERPUTUS -> Warna.Merah
    }
    KartuPutih(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Memory, contentDescription = null, tint = Warna.BiruIkon)
            Spacer(Modifier.width(8.dp))
            Text("Info Deteksi & Koneksi", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Warna.TeksUtama)
        }
        Spacer(Modifier.height(6.dp))
        BarisDetail("Status Database", labelDb, warnaNilai = warnaDb)
        HorizontalDivider(color = Warna.Garis)
        BarisDetail("Perangkat", terbaru.deviceId)
        HorizontalDivider(color = Warna.Garis)
        BarisDetail("Deteksi Terakhir", Aturan.formatWaktu(terbaru.createdAt, zona))
    }
}

@Composable
private fun BarisDetail(label: String, nilai: String, warnaNilai: Color = Warna.TeksUtama) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 13.sp, color = Warna.TeksSekunder, modifier = Modifier.weight(1f))
        Text(nilai, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = warnaNilai, textAlign = TextAlign.End)
    }
}

@Composable
private fun KartuKecil(
    ikon: ImageVector,
    warnaIkon: Color,
    judul: String,
    nilai: String,
    modifier: Modifier = Modifier,
    keterangan: String? = null,
) {
    KartuPutih(modifier) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(ikon, contentDescription = null, tint = warnaIkon, modifier = Modifier.size(36.dp))
            Spacer(Modifier.height(6.dp))
            Text(judul, fontSize = 14.sp, color = Warna.TeksUtama)
            Text(nilai, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Warna.TeksUtama)
            if (keterangan != null) {
                Spacer(Modifier.height(2.dp))
                Text(keterangan, fontSize = 11.sp, color = Warna.TeksSekunder)
            }
        }
    }
}

// ---------------------------------------------------------------- Preview

private val contohDeteksi = Deteksi(
    id = 1,
    createdAt = Instant.parse("2026-12-01T02:35:00Z"),
    terisi = true,
    jumlahOrang = 2,
    confidence = 96.5,
    rssi = -68,
    rateHz = 10.0,
    statusSinyal = StatusSinyal.OK,
    versiModel = "v0.1-dev",
    mode = ModeDeteksi.REPLAY,
    deviceId = "esp32-room-01",
)

@Preview(showBackground = true, heightDp = 900)
@Composable
private fun PreviewBeranda() {
    WiFiSenseTheme {
        BerandaKonten(
            state = BerandaUiState(
                konten = UiState.Berhasil(DataBeranda(contohDeteksi, listOf(0, 1, 2, 2, 3, 2, 2))),
                online = true,
                statusTampilan = StatusTampilan.LIVE,
                statusDatabase = StatusKoneksiDatabase.TERHUBUNG,
            ),
            onCobaLagi = {},
            zona = ZoneId.of("Asia/Jakarta"),
        )
    }
}

@Preview(showBackground = true, heightDp = 500)
@Composable
private fun PreviewBerandaGagal() {
    WiFiSenseTheme {
        BerandaKonten(
            state = BerandaUiState(
                konten = UiState.Gagal("Tidak dapat terhubung ke server."),
                statusTampilan = StatusTampilan.OFFLINE,
                statusDatabase = StatusKoneksiDatabase.TERPUTUS,
            ),
            onCobaLagi = {},
        )
    }
}
