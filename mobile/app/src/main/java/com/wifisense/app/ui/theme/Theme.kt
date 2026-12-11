package com.wifisense.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight

/** Palet warna sesuai mockup. */
object Warna {
    val Biru = Color(0xFF1A4FC4)
    val BiruTua = Color(0xFF123A94)
    val BiruMuda = Color(0xFFE3ECFB)
    val BiruIkon = Color(0xFF2F6FE0)
    val Latar = Color(0xFFF5F7FB)
    val Putih = Color.White
    val TeksUtama = Color(0xFF111827)
    val TeksSekunder = Color(0xFF6B7280)
    val Garis = Color(0xFFE5E9F2)
    val Hijau = Color(0xFF22C55E)
    val HijauTua = Color(0xFF16A34A)
    val Kuning = Color(0xFFD97706)
    val KuningMuda = Color(0xFFFEF3C7)
    val Abu = Color(0xFF9CA3AF)
    val Merah = Color(0xFFDC2626)
}

private val SkemaWarna = lightColorScheme(
    primary = Warna.Biru,
    onPrimary = Color.White,
    primaryContainer = Warna.BiruMuda,
    onPrimaryContainer = Warna.BiruTua,
    secondary = Warna.BiruIkon,
    background = Warna.Latar,
    onBackground = Warna.TeksUtama,
    surface = Warna.Putih,
    onSurface = Warna.TeksUtama,
    surfaceVariant = Warna.BiruMuda,
    onSurfaceVariant = Warna.TeksSekunder,
    outline = Warna.Abu,
    outlineVariant = Warna.Garis,
    error = Warna.Merah,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = Warna.Putih,
    surfaceContainerLow = Warna.Putih,
    surfaceContainer = Warna.Putih,
    surfaceContainerHigh = Warna.Putih,
    surfaceContainerHighest = Warna.Latar,
)

private val dasar = Typography()

private val Tipografi = Typography(
    headlineMedium = dasar.headlineMedium.copy(fontWeight = FontWeight.Bold),
    titleLarge = dasar.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = dasar.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = dasar.labelLarge.copy(fontWeight = FontWeight.SemiBold),
)

/** Tema aplikasi (selalu terang, mengikuti mockup). */
@Composable
fun WiFiSenseTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = SkemaWarna, typography = Tipografi, content = content)
}
