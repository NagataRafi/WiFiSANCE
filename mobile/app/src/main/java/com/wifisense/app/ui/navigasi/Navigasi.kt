package com.wifisense.app.ui.navigasi

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.wifisense.app.AppContainer
import com.wifisense.app.ui.beranda.BerandaScreen
import com.wifisense.app.ui.beranda.BerandaViewModel
import com.wifisense.app.ui.detail.DetailRuanganViewModel
import com.wifisense.app.ui.pengaturan.PengaturanScreen
import com.wifisense.app.ui.pengaturan.PengaturanViewModel
import com.wifisense.app.ui.riwayat.RiwayatScreen
import com.wifisense.app.ui.riwayat.RiwayatViewModel
import com.wifisense.app.ui.theme.Warna

/** Tiga tab bottom navigation. */
enum class Tab(val rute: String, val label: String, val ikon: ImageVector) {
    BERANDA("beranda", "Beranda", Icons.Filled.Home),
    RIWAYAT("riwayat", "Riwayat", Icons.Outlined.Schedule),
    PENGATURAN("pengaturan", "Pengaturan", Icons.Filled.Settings),
}

/** Kerangka utama: NavHost + bottom navigation. */
@Composable
fun WiFiSenseNavigasi(container: AppContainer) {
    val navController = rememberNavController()
    val entri by navController.currentBackStackEntryAsState()
    val tujuan = entri?.destination

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                Tab.entries.forEach { tab ->
                    val dipilih = tujuan?.hierarchy?.any { it.route == tab.rute } == true
                    NavigationBarItem(
                        selected = dipilih,
                        onClick = { navController.bukaTab(tab) },
                        icon = { Icon(tab.ikon, contentDescription = null) },
                        label = { Text(tab.label, fontWeight = if (dipilih) FontWeight.Bold else FontWeight.Normal) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Warna.Biru,
                            selectedTextColor = Warna.Biru,
                            unselectedIconColor = Warna.Abu,
                            unselectedTextColor = Warna.Abu,
                            indicatorColor = Color.Transparent,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Tab.BERANDA.rute,
            modifier = Modifier.padding(padding),
        ) {
            composable(Tab.BERANDA.rute) {
                BerandaScreen(
                    viewModel = viewModel {
                        BerandaViewModel(
                            repository = container.repository,
                            notifikasiDeteksi = container.notifikasiDeteksi,
                            preferensiNotifikasi = container.preferensiNotifikasi,
                        )
                    },
                    detailViewModel = viewModel { DetailRuanganViewModel(container.repository) },
                )
            }
            composable(Tab.RIWAYAT.rute) {
                RiwayatScreen(
                    viewModel = viewModel { RiwayatViewModel(container.repository) },
                    onKembali = { navController.bukaTab(Tab.BERANDA) },
                )
            }
            composable(Tab.PENGATURAN.rute) {
                PengaturanScreen(
                    viewModel = viewModel {
                        PengaturanViewModel(
                            repository = container.repository,
                            preferensiNotifikasi = container.preferensiNotifikasi,
                        )
                    },
                    versiAplikasi = container.versiAplikasi,
                )
            }
        }
    }
}

/** Pindah tab tanpa menumpuk back stack; state tiap tab disimpan dan dipulihkan. */
private fun NavHostController.bukaTab(tab: Tab) {
    navigate(tab.rute) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
