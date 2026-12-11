package com.wifisense.app.ui.riwayat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wifisense.app.data.Aturan
import com.wifisense.app.data.Deteksi
import com.wifisense.app.data.ModeDeteksi
import com.wifisense.app.data.StatusSinyal
import com.wifisense.app.ui.UiState
import com.wifisense.app.ui.komponen.ChipStatus
import com.wifisense.app.ui.komponen.IkonGrupKotak
import com.wifisense.app.ui.komponen.JudulHeader
import com.wifisense.app.ui.komponen.KartuPutih
import com.wifisense.app.ui.komponen.KerangkaLayar
import com.wifisense.app.ui.komponen.TampilanMemuat
import com.wifisense.app.ui.komponen.TampilanPesan
import com.wifisense.app.ui.theme.Warna
import com.wifisense.app.ui.theme.WiFiSenseTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** Layar Riwayat Deteksi yang terhubung ke [RiwayatViewModel]. */
@Composable
fun RiwayatScreen(viewModel: RiwayatViewModel, onKembali: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Muat ulang setiap kali layar dibuka agar riwayat selalu terbaru.
    LaunchedEffect(Unit) { viewModel.muat() }
    RiwayatKonten(
        state = state,
        onKembali = onKembali,
        onRefresh = viewModel::refresh,
        onPilihTanggal = viewModel::pilihTanggal,
    )
}

/** Isi layar Riwayat tanpa ViewModel (dipakai juga oleh @Preview). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RiwayatKonten(
    state: RiwayatUiState,
    onKembali: () -> Unit,
    onRefresh: () -> Unit,
    onPilihTanggal: (LocalDate?) -> Unit,
    zona: ZoneId = ZoneId.systemDefault(),
) {
    var tampilkanKalender by rememberSaveable { mutableStateOf(false) }

    KerangkaLayar(
        header = {
            IconButton(onClick = onKembali) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali ke Beranda", tint = Color.White)
            }
            Spacer(Modifier.width(8.dp))
            JudulHeader("Riwayat Deteksi", Modifier.weight(1f))
            IconButton(onClick = { tampilkanKalender = true }) {
                Icon(Icons.Outlined.CalendarMonth, contentDescription = "Pilih tanggal", tint = Color.White)
            }
        },
    ) {
        PullToRefreshBox(
            isRefreshing = state.sedangRefresh,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "filter") { LabelFilter(state.tanggal) }
                when (val konten = state.konten) {
                    UiState.Memuat -> item(key = "memuat") { TampilanMemuat(Modifier.padding(top = 120.dp)) }
                    UiState.Kosong -> item(key = "kosong") {
                        TampilanPesan(
                            ikon = Icons.Outlined.EventBusy,
                            judul = "Tidak ada data",
                            pesan = "Belum ada riwayat deteksi untuk tanggal ini. Coba pilih tanggal lain atau \"Semua\".",
                        )
                    }
                    is UiState.Gagal -> item(key = "gagal") {
                        TampilanPesan(
                            ikon = Icons.Outlined.CloudOff,
                            judul = "Gagal memuat riwayat",
                            pesan = konten.pesan,
                            teksTombol = "Coba Lagi",
                            onTombol = onRefresh,
                        )
                    }
                    is UiState.Berhasil -> items(konten.data, key = { it.id }) { ItemRiwayat(it, zona) }
                }
            }
        }
    }

    if (tampilkanKalender) {
        DialogKalender(
            tanggalAwal = state.tanggal,
            zona = zona,
            onPilih = {
                tampilkanKalender = false
                onPilihTanggal(it)
            },
            onTutup = { tampilkanKalender = false },
        )
    }
}

@Composable
private fun LabelFilter(tanggal: LocalDate?) {
    Text(
        text = if (tanggal == null) "Menampilkan: Semua tanggal" else "Menampilkan: ${Aturan.formatTanggal(tanggal)}",
        color = Warna.TeksSekunder,
        fontSize = 13.sp,
        modifier = Modifier.padding(start = 4.dp),
    )
}

@Composable
private fun ItemRiwayat(deteksi: Deteksi, zona: ZoneId) {
    KartuPutih(Modifier.fillMaxWidth(), jarakDalam = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IkonGrupKotak()
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = Aturan.teksHunian(deteksi.jumlahOrang, deteksi.terisi),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Warna.TeksUtama,
                )
                Text(Aturan.formatWaktu(deteksi.createdAt, zona), fontSize = 14.sp, color = Warna.TeksSekunder)
            }
            Column(horizontalAlignment = Alignment.End) {
                ChipStatus(Aturan.statusRuangan(deteksi.terisi))
                if (deteksi.mode != ModeDeteksi.LIVE) {
                    Spacer(Modifier.height(6.dp))
                    ChipStatus(
                        teks = Aturan.labelMode(deteksi.mode),
                        warnaLatar = Warna.KuningMuda,
                        warnaTeks = Warna.Kuning,
                    )
                }
            }
        }
    }
}

/**
 * DatePicker untuk filter riwayat. DatePicker Material 3 memakai milidetik UTC tengah malam,
 * jadi konversi dilakukan dengan [ZoneOffset.UTC].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DialogKalender(tanggalAwal: LocalDate?, zona: ZoneId, onPilih: (LocalDate?) -> Unit, onTutup: () -> Unit) {
    val hariIni = remember(zona) { LocalDate.now(zona) }
    val stateKalender = rememberDatePickerState(
        initialSelectedDateMillis = (tanggalAwal ?: hariIni).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean = !keTanggal(utcTimeMillis).isAfter(hariIni)
            override fun isSelectableYear(year: Int): Boolean = year <= hariIni.year
        },
    )
    DatePickerDialog(
        onDismissRequest = onTutup,
        confirmButton = {
            TextButton(onClick = { onPilih(stateKalender.selectedDateMillis?.let(::keTanggal) ?: hariIni) }) { Text("Pilih") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onPilih(null) }) { Text("Semua") }
                TextButton(onClick = onTutup) { Text("Batal") }
            }
        },
    ) {
        DatePicker(
            state = stateKalender,
            title = { Text("Filter tanggal riwayat", modifier = Modifier.padding(start = 24.dp, top = 16.dp)) },
        )
    }
}

private fun keTanggal(utcMillis: Long): LocalDate = Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate()

// ---------------------------------------------------------------- Preview

private val zonaPreview: ZoneId = ZoneId.of("Asia/Jakarta")

@Preview(showBackground = true, heightDp = 800)
@Composable
private fun PreviewRiwayat() {
    val data = listOf(2 to "02:35", 1 to "02:32", 0 to "02:28", 3 to "02:25", 1 to "02:21").mapIndexed { i, (jumlah, jam) ->
        Deteksi(
            id = i.toLong(),
            createdAt = Instant.parse("2026-12-01T$jam:00Z"),
            terisi = jumlah > 0,
            jumlahOrang = if (i == 1) null else jumlah,
            confidence = 95.0,
            rssi = -65,
            rateHz = 10.0,
            statusSinyal = StatusSinyal.OK,
            versiModel = "v0.1-dev",
            mode = if (i == 0) ModeDeteksi.LIVE else ModeDeteksi.REPLAY,
            deviceId = "esp32-room-01",
        )
    }
    WiFiSenseTheme {
        RiwayatKonten(
            state = RiwayatUiState(konten = UiState.Berhasil(data), tanggal = LocalDate.of(2026, 12, 1)),
            onKembali = {},
            onRefresh = {},
            onPilihTanggal = {},
            zona = zonaPreview,
        )
    }
}

@Preview(showBackground = true, heightDp = 500)
@Composable
private fun PreviewRiwayatKosong() {
    WiFiSenseTheme {
        RiwayatKonten(
            state = RiwayatUiState(konten = UiState.Kosong, tanggal = null),
            onKembali = {},
            onRefresh = {},
            onPilihTanggal = {},
            zona = zonaPreview,
        )
    }
}
