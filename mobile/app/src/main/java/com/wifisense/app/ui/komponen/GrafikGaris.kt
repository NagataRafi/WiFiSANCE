package com.wifisense.app.ui.komponen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wifisense.app.ui.theme.Warna

/**
 * Grafik garis sederhana yang digambar dengan Canvas.
 *
 * @param nilai data dari kiri (terlama) ke kanan (terbaru).
 * @param nilaiMaks batas atas sumbu Y (sumbu Y selalu mulai dari 0).
 */
@Composable
fun GrafikGaris(
    nilai: List<Int>,
    nilaiMaks: Int,
    modifier: Modifier = Modifier,
    tinggi: Dp = 170.dp,
) {
    val pengukurTeks = rememberTextMeasurer()
    val gayaLabel = TextStyle(fontSize = 12.sp, color = Warna.TeksSekunder)
    val maks = nilaiMaks.coerceAtLeast(1)
    val deskripsi = "Grafik jumlah orang: " + nilai.joinToString()

    Canvas(
        modifier
            .fillMaxWidth()
            .height(tinggi)
            .semantics { contentDescription = deskripsi },
    ) {
        val lebarLabel = 20.dp.toPx()
        val kiri = lebarLabel + 4.dp.toPx()
        val kanan = size.width - 8.dp.toPx()
        val atas = 8.dp.toPx()
        val bawah = size.height - 8.dp.toPx()
        val lebar = kanan - kiri
        val tinggiArea = bawah - atas
        val tebalGaris = 1.dp.toPx()

        // Garis bantu horizontal + label sumbu Y (0..maks).
        for (y in 0..maks) {
            val py = bawah - tinggiArea * y / maks
            drawLine(Warna.Garis, Offset(kiri, py), Offset(kanan, py), strokeWidth = tebalGaris)
            val label = pengukurTeks.measure(y.toString(), gayaLabel)
            drawText(label, topLeft = Offset(0f, py - label.size.height / 2f))
        }
        // Garis sumbu Y dan beberapa garis bantu vertikal.
        val jumlahKolom = 4
        for (i in 0..jumlahKolom) {
            val px = kiri + lebar * i / jumlahKolom
            drawLine(Warna.Garis, Offset(px, atas), Offset(px, bawah), strokeWidth = tebalGaris)
        }
        if (nilai.isEmpty()) return@Canvas

        val titik = nilai.mapIndexed { i, v ->
            val x = if (nilai.size == 1) kiri + lebar / 2 else kiri + lebar * i / (nilai.size - 1)
            Offset(x, bawah - tinggiArea * (v.coerceIn(0, maks).toFloat() / maks))
        }
        val garis = Path().apply {
            moveTo(titik.first().x, titik.first().y)
            titik.drop(1).forEach { lineTo(it.x, it.y) }
        }
        val area = Path().apply {
            addPath(garis)
            lineTo(titik.last().x, bawah)
            lineTo(titik.first().x, bawah)
            close()
        }
        drawPath(
            area,
            brush = Brush.verticalGradient(
                listOf(Warna.Biru.copy(alpha = 0.25f), Warna.Biru.copy(alpha = 0.02f)),
                startY = atas,
                endY = bawah,
            ),
        )
        drawPath(
            garis,
            Warna.BiruIkon,
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        titik.forEach {
            drawCircle(Color.White, radius = 5.dp.toPx(), center = it)
            drawCircle(Warna.BiruIkon, radius = 5.dp.toPx(), center = it, style = Stroke(width = 2.dp.toPx()))
        }
    }
}
