package com.wifisense.app.ui.komponen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.MeetingRoom
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wifisense.app.data.Aturan
import com.wifisense.app.ui.theme.Warna
import com.wifisense.app.ui.theme.WiFiSenseTheme
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first

/**
 * Kartu visualisasi hunian / jumlah orang di dalam ruangan.
 *
 * - Jika [jumlahOrang] tersedia (non-null): menampilkan ikon manusia + angka jumlah orang.
 * - Jika [jumlahOrang] bernilai `null`: menampilkan ikon dan teks "Ada orang" atau "Kosong"
 *   dari [terisi], tanpa angka dan tanpa kalimat "0 orang".
 */
@Composable
fun VisualisasiJumlahOrang(
    jumlahOrang: Int?,
    terisi: Boolean,
    modifier: Modifier = Modifier,
    dataLama: Boolean = false,
    onKlikStatusRuangan: (() -> Unit)? = null,
) {
    val warnaLatar = if (dataLama) Warna.Garis.copy(alpha = 0.7f) else Warna.BiruMuda.copy(alpha = 0.7f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(BentukKartu)
            .background(warnaLatar)
            .alpha(if (dataLama) 0.65f else 1f)
            .padding(horizontal = 16.dp, vertical = 20.dp)
            .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (dataLama) {
            ChipStatus(
                teks = "Data terakhir",
                warnaLatar = Warna.Putih,
                warnaTeks = Warna.TeksSekunder,
            )
            Spacer(Modifier.height(10.dp))
        }

        if (jumlahOrang == null) {
            AreaVisualTanpaAngka(terisi = terisi)
        } else {
            val jumlahValid = jumlahOrang.coerceAtLeast(0)
            AreaVisualIkonManusia(jumlahOrang = jumlahValid)

            Spacer(Modifier.height(14.dp))

            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "$jumlahValid",
                    fontSize = 36.sp,
                    lineHeight = 40.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Warna.TeksUtama,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Orang Terdeteksi",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                    color = Warna.TeksUtama,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        ChipStatus(
            teks = "Ruangan ${Aturan.statusRuangan(terisi)}",
            ikon = Icons.Filled.Groups,
            ikonAkhir = if (onKlikStatusRuangan != null) Icons.AutoMirrored.Filled.KeyboardArrowRight else null,
            onClick = onKlikStatusRuangan,
        )
    }
}

@Composable
private fun AreaVisualTanpaAngka(terisi: Boolean) {
    val label = Aturan.teksHunian(jumlahOrang = null, terisi = terisi)
    val ikon = if (terisi) Icons.Filled.Groups else Icons.Outlined.MeetingRoom
    val warnaIkon = if (terisi) Warna.BiruIkon else Warna.Abu

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 112.dp)
            .semantics { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            modifier = Modifier.size(68.dp),
            shape = CircleShape,
            color = Warna.Putih.copy(alpha = 0.9f),
            border = BorderStroke(1.dp, if (terisi) Warna.BiruIkon.copy(alpha = 0.25f) else Warna.Garis),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = ikon,
                    contentDescription = null,
                    tint = warnaIkon,
                    modifier = Modifier.size(36.dp),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = label,
            fontSize = 26.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Warna.TeksUtama,
            textAlign = TextAlign.Center,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AreaVisualIkonManusia(jumlahOrang: Int) {
    // Mempertahankan jumlah slot selama animasi fade-out ikon yang berkurang masih berjalan.
    var jumlahSlot by remember { mutableIntStateOf(jumlahOrang) }
    if (jumlahOrang > jumlahSlot) {
        jumlahSlot = jumlahOrang
    }

    val statusSlot = remember { mutableMapOf<Int, MutableTransitionState<Boolean>>() }

    // Pangkas slot berlebih hanya setelah animasi keluar seluruh slot tersebut selesai.
    LaunchedEffect(jumlahOrang, jumlahSlot) {
        if (jumlahSlot > jumlahOrang) {
            snapshotFlow {
                (jumlahOrang until jumlahSlot).all { indeks ->
                    val state = statusSlot[indeks]
                    state == null || (!state.currentState && !state.targetState)
                }
            }
                .filter { selesai -> selesai }
                .first()
            for (indeks in jumlahOrang until jumlahSlot) {
                statusSlot.remove(indeks)
            }
            jumlahSlot = jumlahOrang
        }
    }

    val ukuranBadge = ukuranBadgeUntuk(jumlahOrang)
    val jarakIkon = if (jumlahOrang > 12) 8.dp else 12.dp
    val deskripsiAksesibilitas = if (jumlahOrang == 0) {
        "Tidak ada orang di dalam ruangan"
    } else {
        "$jumlahOrang ikon manusia terdeteksi di dalam ruangan"
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 112.dp)
            .semantics { contentDescription = deskripsiAksesibilitas },
        contentAlignment = Alignment.Center,
    ) {
        // State 0 orang: ilustrasi ruangan kosong + indikator "Tidak ada orang".
        AnimatedVisibility(
            visible = jumlahOrang == 0,
            enter = fadeIn(tween(DURASI_MASUK_MS)) + scaleIn(
                initialScale = 0.9f,
                animationSpec = tween(DURASI_MASUK_MS),
            ),
            exit = fadeOut(tween(DURASI_KELUAR_MS)) + scaleOut(
                targetScale = 0.9f,
                animationSpec = tween(DURASI_KELUAR_MS),
            ),
        ) {
            IlustrasiRuanganKosong()
        }

        // State >= 1 orang: tepat sebanyak `jumlahOrang` ikon manusia yang tersusun responsif.
        if (jumlahSlot > 0) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.Center,
            ) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(jarakIkon, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(jarakIkon),
                ) {
                    for (indeks in 0 until jumlahSlot) {
                        key(indeks) {
                            val transitionState = remember {
                                MutableTransitionState(false).also { statusSlot[indeks] = it }
                            }
                            transitionState.targetState = indeks < jumlahOrang

                            AnimatedVisibility(
                                visibleState = transitionState,
                                enter = fadeIn(tween(DURASI_MASUK_MS)) + scaleIn(
                                    initialScale = 0.65f,
                                    animationSpec = tween(DURASI_MASUK_MS),
                                ),
                                exit = fadeOut(tween(DURASI_KELUAR_MS)) + scaleOut(
                                    targetScale = 0.65f,
                                    animationSpec = tween(DURASI_KELUAR_MS),
                                ),
                            ) {
                                IkonManusia(ukuranBadge = ukuranBadge, indeks = indeks)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IlustrasiRuanganKosong() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.padding(vertical = 6.dp),
    ) {
        Surface(
            modifier = Modifier.size(68.dp),
            shape = CircleShape,
            color = Warna.Putih.copy(alpha = 0.85f),
            border = BorderStroke(1.dp, Warna.Garis),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.MeetingRoom,
                    contentDescription = null,
                    tint = Warna.Abu,
                    modifier = Modifier.size(36.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Tidak ada orang",
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = Warna.TeksSekunder,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun IkonManusia(ukuranBadge: Dp, indeks: Int) {
    Surface(
        modifier = Modifier.size(ukuranBadge),
        shape = RoundedCornerShape(16.dp),
        color = Warna.Putih,
        border = BorderStroke(1.dp, Warna.BiruIkon.copy(alpha = 0.22f)),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Filled.Person,
                contentDescription = "Orang ke-${indeks + 1}",
                tint = Warna.BiruIkon,
                modifier = Modifier.size(ukuranBadge * 0.62f),
            )
        }
    }
}

private fun ukuranBadgeUntuk(jumlahOrang: Int): Dp = when {
    jumlahOrang <= 4 -> 58.dp
    jumlahOrang <= 12 -> 48.dp
    else -> 40.dp
}

private const val DURASI_MASUK_MS = 260
private const val DURASI_KELUAR_MS = 200

// ---------------------------------------------------------------- Preview

@Preview(showBackground = true)
@Composable
private fun PreviewKosong() {
    WiFiSenseTheme {
        VisualisasiJumlahOrang(jumlahOrang = 0, terisi = false, modifier = Modifier.padding(16.dp))
    }
}

@Preview(showBackground = true)
@Composable
private fun PreviewTanpaAngkaTerisi() {
    WiFiSenseTheme {
        VisualisasiJumlahOrang(jumlahOrang = null, terisi = true, modifier = Modifier.padding(16.dp))
    }
}

@Preview(showBackground = true)
@Composable
private fun PreviewTigaOrang() {
    WiFiSenseTheme {
        VisualisasiJumlahOrang(jumlahOrang = 3, terisi = true, modifier = Modifier.padding(16.dp))
    }
}
