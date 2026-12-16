package com.wifisense.app.ui.detail

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wifisense.app.data.Deteksi
import com.wifisense.app.data.DeteksiDto
import com.wifisense.app.ui.theme.Warna
import java.util.Locale

enum class LapisanHeatmap(val label: String) {
    AMPLITUDO("Amplitudo"),
    VARIASI("Variasi"),
}

/** Fungsi murni dan palet warna heatmap CSI (dipisah agar mudah diuji unit test). */
object HeatmapCsiMath {
    const val MAKS_KOLOM = 60
    const val JUMLAH_SUBCARRIER = DeteksiDto.PANJANG_PROFIL

    val WARNA_BIRU_TUA = Color(0xFF0F2C6E)
    val WARNA_HIJAU = Color(0xFF16A34A)
    val WARNA_KUNING = Color(0xFFFACC15)
    val WARNA_TANPA_PROFIL = Color(0xFFD1D5DB)
    val WARNA_SLOT_KOSONG = Color(0xFFF3F4F6)

    /** Mengambil profil sesuai [lapisan] dari satu baris [Deteksi]. */
    fun profilUntuk(deteksi: Deteksi, lapisan: LapisanHeatmap): List<Double>? = when (lapisan) {
        LapisanHeatmap.AMPLITUDO -> deteksi.profilAmp
        LapisanHeatmap.VARIASI -> deteksi.profilVar
    }

    /** Menghitung persentil ke-[p] (0..100) dengan interpolasi linear dari nilai finit. */
    fun persentil(nilai: List<Double>, p: Double): Double? {
        val finit = nilai.filter { it.isFinite() }.sorted()
        if (finit.isEmpty()) return null
        if (finit.size == 1) return finit[0]
        val pTerbatas = p.coerceIn(0.0, 100.0)
        val pos = (pTerbatas / 100.0) * (finit.size - 1)
        val bawah = pos.toInt()
        val atas = minOf(bawah + 1, finit.lastIndex)
        val fraksi = pos - bawah
        return finit[bawah] + fraksi * (finit[atas] - finit[bawah])
    }

    /** Menghitung rentang skala warna (persentil 5 hingga persentil 95) dari buffer profil. */
    fun rentangSkalaBuffer(kolom: List<List<Double>?>): Pair<Double, Double>? {
        val semua = ArrayList<Double>()
        for (profil in kolom) {
            if (profil != null) {
                for (v in profil) {
                    if (v.isFinite()) semua += v
                }
            }
        }
        if (semua.isEmpty()) return null
        val minVal = persentil(semua, 5.0) ?: return null
        val maxVal = persentil(semua, 95.0) ?: return null
        return minVal to maxVal
    }

    /** Menormalisasi [nilai] ke rentang `0f..1f` berdasarkan [minSkala]..[maxSkala]. */
    fun normalisasiNilai(nilai: Double, minSkala: Double, maxSkala: Double): Float {
        if (!nilai.isFinite() || !minSkala.isFinite() || !maxSkala.isFinite()) return 0f
        if (maxSkala <= minSkala) return 0.5f
        return ((nilai - minSkala) / (maxSkala - minSkala)).toFloat().coerceIn(0f, 1f)
    }

    /**
     * Memetakan nilai subcarrier ke palet biru tua -> hijau -> kuning.
     * Nilai `null` atau tidak finit dipetakan ke [WARNA_TANPA_PROFIL] (abu-abu).
     */
    fun warnaHeatmap(nilai: Double?, minSkala: Double, maxSkala: Double): Color {
        if (nilai == null || !nilai.isFinite()) return WARNA_TANPA_PROFIL
        val t = normalisasiNilai(nilai, minSkala, maxSkala)
        return if (t <= 0.5f) {
            lerp(WARNA_BIRU_TUA, WARNA_HIJAU, t * 2f)
        } else {
            lerp(WARNA_HIJAU, WARNA_KUNING, (t - 0.5f) * 2f)
        }
    }
}

/**
 * Menggambar heatmap CSI (sumbu X: 60 kolom waktu terakhir, sumbu Y: subcarrier 1..56)
 * memakai Compose Canvas, lengkap dengan colorbar min/maks dan label sumbu.
 */
@Composable
fun HeatmapCsi(
    kolomProfil: List<List<Double>?>,
    lapisan: LapisanHeatmap,
    modifier: Modifier = Modifier,
) {
    val skala = remember(kolomProfil) { HeatmapCsiMath.rentangSkalaBuffer(kolomProfil) }
    val minSkala = skala?.first ?: 0.0
    val maxSkala = skala?.second ?: 1.0
    val desimal = if (lapisan == LapisanHeatmap.AMPLITUDO) "%.1f" else "%.2f"

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .width(28.dp)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End,
            ) {
                Text("56", fontSize = 10.sp, color = Warna.TeksSekunder)
                Text("Sub", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Warna.TeksSekunder)
                Text("1", fontSize = 10.sp, color = Warna.TeksSekunder)
            }
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, Warna.Garis, RoundedCornerShape(8.dp)),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val totalKolom = HeatmapCsiMath.MAKS_KOLOM
                    val jumlahBaris = HeatmapCsiMath.JUMLAH_SUBCARRIER
                    val lebarSel = size.width / totalKolom
                    val tinggiSel = size.height / jumlahBaris

                    val dataTerakhir = kolomProfil.takeLast(totalKolom)
                    val offsetKiri = totalKolom - dataTerakhir.size

                    if (offsetKiri > 0) {
                        drawRect(
                            color = HeatmapCsiMath.WARNA_SLOT_KOSONG,
                            topLeft = Offset.Zero,
                            size = Size(offsetKiri * lebarSel, size.height),
                        )
                    }

                    for (idx in dataTerakhir.indices) {
                        val x = (offsetKiri + idx) * lebarSel
                        val profil = dataTerakhir[idx]
                        if (profil == null || profil.size != jumlahBaris) {
                            drawRect(
                                color = HeatmapCsiMath.WARNA_TANPA_PROFIL,
                                topLeft = Offset(x, 0f),
                                size = Size(lebarSel + 0.5f, size.height),
                            )
                        } else {
                            for (sub in 0 until jumlahBaris) {
                                // Subcarrier 1 di bawah, subcarrier 56 di atas
                                val y = (jumlahBaris - 1 - sub) * tinggiSel
                                val warna = HeatmapCsiMath.warnaHeatmap(profil[sub], minSkala, maxSkala)
                                drawRect(
                                    color = warna,
                                    topLeft = Offset(x, y),
                                    size = Size(lebarSel + 0.5f, tinggiSel + 0.5f),
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 34.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("150 dtk lalu", fontSize = 10.sp, color = Warna.TeksSekunder)
            Text("Waktu (detik lalu)", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = Warna.TeksSekunder)
            Text("0 dtk", fontSize = 10.sp, color = Warna.TeksSekunder)
        }
        Text(
            text = "Subcarrier (1–56)",
            fontSize = 10.sp,
            color = Warna.TeksSekunder,
            modifier = Modifier.padding(start = 34.dp, top = 2.dp),
        )

        Spacer(Modifier.height(10.dp))

        // Colorbar dengan nilai minimum (p5) dan maksimum (p95)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = String.format(Locale.ROOT, desimal, minSkala),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = Warna.TeksUtama,
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(12.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                HeatmapCsiMath.WARNA_BIRU_TUA,
                                HeatmapCsiMath.WARNA_HIJAU,
                                HeatmapCsiMath.WARNA_KUNING,
                            ),
                        ),
                    ),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = String.format(Locale.ROOT, desimal, maxSkala),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = Warna.TeksUtama,
            )
        }
    }
}
