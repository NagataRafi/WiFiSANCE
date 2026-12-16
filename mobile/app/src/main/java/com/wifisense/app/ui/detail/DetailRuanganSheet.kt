package com.wifisense.app.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.SignalCellularAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wifisense.app.R
import com.wifisense.app.data.Aturan
import com.wifisense.app.data.Deteksi
import com.wifisense.app.data.ModeDeteksi
import com.wifisense.app.data.StatusSinyal
import com.wifisense.app.data.StatusTampilan
import com.wifisense.app.ui.komponen.KartuPutih
import com.wifisense.app.ui.theme.Warna
import com.wifisense.app.ui.theme.WiFiSenseTheme
import java.time.Instant
import java.util.Locale

/** ModalBottomSheet "Detail Ruangan" yang bersifat read-only terhadap state Beranda. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailRuanganSheet(
    state: DetailRuanganUiState,
    onPilihLapisan: (LapisanHeatmap) -> Unit,
    onBukaInfoHeatmap: () -> Unit = {},
    onTutupInfoHeatmap: () -> Unit = {},
    onTutup: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onTutup,
        sheetState = sheetState,
        containerColor = Warna.Latar,
    ) {
        DetailRuanganKonten(
            state = state,
            onPilihLapisan = onPilihLapisan,
            onBukaInfoHeatmap = onBukaInfoHeatmap,
            onTutupInfoHeatmap = onTutupInfoHeatmap,
        )
    }
}

@Composable
fun DetailRuanganKonten(
    state: DetailRuanganUiState,
    onPilihLapisan: (LapisanHeatmap) -> Unit,
    onBukaInfoHeatmap: () -> Unit = {},
    onTutupInfoHeatmap: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "Detail Ruangan",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = Warna.TeksUtama,
        )

        BagianJumlahOrang(state = state)

        BagianHeatmapCsi(
            state = state,
            onPilihLapisan = onPilihLapisan,
            onBukaInfoHeatmap = onBukaInfoHeatmap,
        )

        BagianKualitasSinyal(state = state)
    }

    if (state.tampilkanInfoHeatmap) {
        DialogInfoHeatmapCsi(onTutup = onTutupInfoHeatmap)
    }
}

@Composable
private fun BagianJumlahOrang(state: DetailRuanganUiState) {
    val terbaru = state.terbaru
    val jumlah = terbaru?.jumlahOrang

    KartuPutih(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Groups, contentDescription = null, tint = Warna.BiruIkon)
            Spacer(Modifier.width(8.dp))
            Text("Jumlah orang", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Warna.TeksUtama)
        }
        Spacer(Modifier.height(10.dp))

        if (jumlah != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Person,
                    contentDescription = null,
                    tint = Warna.BiruIkon,
                    modifier = Modifier.size(34.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "$jumlah",
                    fontSize = 32.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Warna.TeksUtama,
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = state.judulJumlahOrang,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Warna.TeksUtama,
                    )
                    Text(
                        text = state.subjudulJumlahOrang,
                        fontSize = 12.sp,
                        color = Warna.TeksSekunder,
                    )
                }
            }

            val prob = terbaru.probJumlah
            if (prob != null && prob.size == 4) {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = Warna.Garis)
                Spacer(Modifier.height(10.dp))
                prob.forEachIndexed { kelas, nilai ->
                    BarisPeluangJumlah(kelas = kelas, peluang = nilai)
                }
            }
        } else {
            Text(
                text = state.judulJumlahOrang,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = Warna.TeksUtama,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = state.subjudulJumlahOrang,
                fontSize = 13.sp,
                color = Warna.TeksSekunder,
            )
        }
    }
}

@Composable
private fun BarisPeluangJumlah(kelas: Int, peluang: Double) {
    val fraksi = peluang.coerceIn(0.0, 1.0).toFloat()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$kelas orang",
            fontSize = 12.sp,
            color = Warna.TeksSekunder,
            modifier = Modifier.width(64.dp),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(Warna.Garis),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraksi)
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Warna.BiruIkon),
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = String.format(Locale.ROOT, "%.0f%%", fraksi * 100f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = Warna.TeksUtama,
            modifier = Modifier.width(36.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BagianHeatmapCsi(
    state: DetailRuanganUiState,
    onPilihLapisan: (LapisanHeatmap) -> Unit,
    onBukaInfoHeatmap: () -> Unit,
) {
    KartuPutih(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Heatmap sinyal CSI",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = Warna.TeksUtama,
            )
            IconButton(
                onClick = onBukaInfoHeatmap,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = stringResource(R.string.heatmap_info_content_description),
                    tint = Warna.BiruIkon,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            LapisanHeatmap.entries.forEachIndexed { index, item ->
                SegmentedButton(
                    selected = state.lapisan == item,
                    onClick = { onPilihLapisan(item) },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = LapisanHeatmap.entries.size,
                    ),
                ) {
                    Text(item.label, fontSize = 13.sp)
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        when {
            state.sedangMemuat && !state.adaProfilUntukHeatmap -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Warna.Biru, strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Memuat profil sinyal…", fontSize = 13.sp, color = Warna.TeksSekunder)
                }
            }

            !state.adaProfilUntukHeatmap -> {
                Text(
                    text = "Belum ada data profil sinyal",
                    fontSize = 14.sp,
                    color = Warna.TeksSekunder,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }

            else -> {
                HeatmapCsi(
                    kolomProfil = state.kolomProfilLapisan,
                    lapisan = state.lapisan,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Amplitudo relatif dari sensor, bukan hasil model.",
                    fontSize = 12.sp,
                    color = Warna.TeksSekunder,
                )
            }
        }
    }
}

@Composable
private fun DialogInfoHeatmapCsi(onTutup: () -> Unit) {
    AlertDialog(
        onDismissRequest = onTutup,
        title = {
            Text(
                text = stringResource(R.string.heatmap_info_dialog_judul),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Warna.TeksUtama,
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BagianPenjelasanHeatmap(
                    judul = stringResource(R.string.heatmap_info_label_data),
                    isi = stringResource(R.string.heatmap_info_isi_data),
                )
                BagianPenjelasanHeatmap(
                    judul = stringResource(R.string.heatmap_info_label_amplitudo),
                    isi = stringResource(R.string.heatmap_info_isi_amplitudo),
                )
                BagianPenjelasanHeatmap(
                    judul = stringResource(R.string.heatmap_info_label_variasi),
                    isi = stringResource(R.string.heatmap_info_isi_variasi),
                )
                BagianPenjelasanHeatmap(
                    judul = stringResource(R.string.heatmap_info_label_skala),
                    isi = stringResource(R.string.heatmap_info_isi_skala),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onTutup) {
                Text(stringResource(R.string.heatmap_info_tombol_tutup))
            }
        },
    )
}

@Composable
private fun BagianPenjelasanHeatmap(judul: String, isi: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = judul,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Warna.TeksUtama,
        )
        Text(
            text = isi,
            fontSize = 13.sp,
            color = Warna.TeksSekunder,
        )
    }
}

@Composable
private fun BagianKualitasSinyal(state: DetailRuanganUiState) {
    val terbaru = state.terbaru
    val teksStatus = when (state.statusTampilan) {
        StatusTampilan.LIVE -> "Live"
        StatusTampilan.DIJEDA -> "Dijeda"
        StatusTampilan.OFFLINE -> "Offline"
    }
    KartuPutih(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.SignalCellularAlt, contentDescription = null, tint = Warna.BiruIkon)
            Spacer(Modifier.width(8.dp))
            Text("Kualitas sinyal", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Warna.TeksUtama)
        }
        Spacer(Modifier.height(8.dp))
        BarisKualitas("Status tampilan", teksStatus)
        HorizontalDivider(color = Warna.Garis)
        BarisKualitas("Laju data", Aturan.formatRateHz(terbaru?.rateHz))
        HorizontalDivider(color = Warna.Garis)
        BarisKualitas("Kekuatan sinyal", terbaru?.rssi?.let { "$it dBm" } ?: "-")
    }
}

@Composable
private fun BarisKualitas(label: String, nilai: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, fontSize = 13.sp, color = Warna.TeksSekunder)
        Text(nilai, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Warna.TeksUtama)
    }
}

// ---------------------------------------------------------------- Preview

@Preview(showBackground = true)
@Composable
private fun PreviewDetailRuangan() {
    val contohProfil = List(56) { i -> 15.0 + kotlin.math.sin(i * 0.2) * 5.0 }
    val contohVar = List(56) { i -> 1.5 + kotlin.math.cos(i * 0.2) * 0.6 }
    val contoh = Deteksi(
        id = 1,
        createdAt = Instant.parse("2026-12-16T12:00:00Z"),
        terisi = true,
        jumlahOrang = null,
        confidence = 87.3,
        rssi = -72,
        rateHz = 49.2,
        statusSinyal = StatusSinyal.OK,
        versiModel = "pilot-v2-rf-binary-local",
        mode = ModeDeteksi.LIVE,
        deviceId = "esp32-rx-01",
        profilAmp = contohProfil,
        profilVar = contohVar,
    )
    WiFiSenseTheme {
        DetailRuanganKonten(
            state = DetailRuanganUiState(
                deviceId = "esp32-rx-01",
                terbaru = contoh,
                statusTampilan = StatusTampilan.LIVE,
                bufferKolom = List(20) { contoh.copy(id = it.toLong()) },
            ),
            onPilihLapisan = {},
        )
    }
}
