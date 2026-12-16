package com.wifisense.app.ui.komponen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wifisense.app.data.StatusTampilan
import com.wifisense.app.ui.theme.Warna

/** Bentuk kartu standar: putih, sudut 16dp. */
val BentukKartu = RoundedCornerShape(16.dp)

/**
 * Kerangka setiap layar: header biru di atas, lalu area konten berlatar #F5F7FB
 * dengan sudut atas membulat (seperti mockup).
 */
@Composable
fun KerangkaLayar(
    header: @Composable RowScope.() -> Unit,
    modifier: Modifier = Modifier,
    konten: @Composable BoxScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxSize()
            .background(Warna.Biru),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(72.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = header,
        )
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .background(Warna.Latar),
            content = konten,
        )
    }
}

/** Judul putih tebal di header. */
@Composable
fun JudulHeader(teks: String, modifier: Modifier = Modifier) {
    Text(
        teks,
        modifier = modifier,
        color = Color.White,
        fontSize = 22.sp,
        fontWeight = FontWeight.Bold,
    )
}

/** Logo: ikon rumah dengan ikon orang di dalamnya. */
@Composable
fun LogoRumah(modifier: Modifier = Modifier, ukuran: Dp = 44.dp) {
    Box(modifier.size(ukuran), contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.Home, contentDescription = null, tint = Color.White, modifier = Modifier.size(ukuran))
        Icon(
            Icons.Filled.Groups,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier
                .size(ukuran * 0.5f)
                .offset(y = ukuran * 0.12f),
        )
    }
}

/** Titik warna + label status tampilan: Live, Dijeda, atau Offline. */
@Composable
fun IndikatorStatusTampilan(status: StatusTampilan, modifier: Modifier = Modifier) {
    val (warna, label) = when (status) {
        StatusTampilan.LIVE -> Warna.Hijau to "Live"
        StatusTampilan.DIJEDA -> Warna.Kuning to "Dijeda"
        StatusTampilan.OFFLINE -> Warna.Abu to "Offline"
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(warna),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** Kartu putih bersudut 16dp dengan garis tipis. */
@Composable
fun KartuPutih(
    modifier: Modifier = Modifier,
    jarakDalam: Dp = 16.dp,
    konten: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = BentukKartu,
        color = Warna.Putih,
        border = BorderStroke(1.dp, Warna.Garis),
    ) {
        Column(Modifier.padding(jarakDalam), content = konten)
    }
}

/** Chip status berlatar dapat disesuaikan, opsional dapat diklik dengan ikon panah di akhir. */
@Composable
fun ChipStatus(
    teks: String,
    modifier: Modifier = Modifier,
    ikon: ImageVector? = null,
    ikonAkhir: ImageVector? = null,
    onClick: (() -> Unit)? = null,
    warnaLatar: Color = Warna.BiruMuda,
    warnaTeks: Color = Warna.BiruTua,
    warnaIkon: Color = Warna.BiruIkon,
) {
    val modDasar = modifier
        .clip(CircleShape)
        .background(warnaLatar)
        .let { m ->
            if (onClick != null) {
                m.clickable(onClick = onClick).semantics { role = Role.Button }
            } else {
                m
            }
        }
        .padding(horizontal = 14.dp, vertical = 6.dp)
    Row(
        modDasar,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (ikon != null) {
            Icon(ikon, contentDescription = null, tint = warnaIkon, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(teks, color = warnaTeks, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        if (ikonAkhir != null) {
            Spacer(Modifier.width(4.dp))
            Icon(ikonAkhir, contentDescription = null, tint = warnaTeks, modifier = Modifier.size(18.dp))
        }
    }
}

/** Ikon grup orang di dalam kotak biru muda (dipakai di daftar riwayat). */
@Composable
fun IkonGrupKotak(modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Warna.BiruMuda),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Groups, contentDescription = null, tint = Warna.BiruIkon, modifier = Modifier.size(30.dp))
    }
}

/** Tampilan saat data sedang dimuat. */
@Composable
fun TampilanMemuat(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = Warna.Biru)
    }
}

/** Tampilan pesan (data kosong atau gagal) dengan tombol opsional. */
@Composable
fun TampilanPesan(
    ikon: ImageVector,
    judul: String,
    pesan: String,
    modifier: Modifier = Modifier,
    teksTombol: String? = null,
    onTombol: () -> Unit = {},
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(ikon, contentDescription = null, tint = Warna.Abu, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(12.dp))
        Text(judul, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(
            pesan,
            style = MaterialTheme.typography.bodyMedium,
            color = Warna.TeksSekunder,
            textAlign = TextAlign.Center,
        )
        if (teksTombol != null) {
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = onTombol) { Text(teksTombol) }
        }
    }
}
