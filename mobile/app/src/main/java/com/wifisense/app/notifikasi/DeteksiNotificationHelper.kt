package com.wifisense.app.notifikasi

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.wifisense.app.MainActivity
import com.wifisense.app.R

/** Abstraksi pengiriman notifikasi agar ViewModel mudah diuji tanpa dependensi Android SDK. */
interface NotifikasiDeteksi {
    fun tampilkanTersambung()
    fun tampilkanRuanganTerisi()
}

/** Pengirim notifikasi Android memakai [NotificationManagerCompat] dan [NotificationChannel]. */
class DeteksiNotificationHelper(context: Context) : NotifikasiDeteksi {

    private val appContext = context.applicationContext
    private val manager = NotificationManagerCompat.from(appContext)

    init {
        buatChannel()
    }

    fun buatChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val systemManager = appContext.getSystemService(NotificationManager::class.java) ?: return
        val channelKoneksi = NotificationChannel(
            CHANNEL_KONEKSI,
            NAMA_CHANNEL_KONEKSI,
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        val channelHunian = NotificationChannel(
            CHANNEL_HUNIAN,
            NAMA_CHANNEL_HUNIAN,
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        systemManager.createNotificationChannel(channelKoneksi)
        systemManager.createNotificationChannel(channelHunian)
    }

    override fun tampilkanTersambung() {
        kirim(
            id = ID_NOTIF_KONEKSI,
            channelId = CHANNEL_KONEKSI,
            judul = JUDUL_TERSAMBUNG,
            isi = ISI_TERSAMBUNG,
        )
    }

    override fun tampilkanRuanganTerisi() {
        kirim(
            id = ID_NOTIF_HUNIAN,
            channelId = CHANNEL_HUNIAN,
            judul = JUDUL_TERISI,
            isi = ISI_TERISI,
        )
    }

    private fun kirim(id: Int, channelId: String, judul: String, isi: String) {
        if (!izinTersedia()) return
        buatChannel()

        val intent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            appContext,
            id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(appContext, channelId)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(judul)
            .setContentText(isi)
            .setStyle(NotificationCompat.BigTextStyle().bigText(isi))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        try {
            manager.notify(id, builder.build())
        } catch (_: SecurityException) {
            // Izin notifikasi dicabut saat runtime; jangan membuat aplikasi crash.
        }
    }

    private fun izinTersedia(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return manager.areNotificationsEnabled()
    }

    companion object {
        const val CHANNEL_KONEKSI = "wifisense_connection"
        const val NAMA_CHANNEL_KONEKSI = "Status Koneksi Database"
        const val CHANNEL_HUNIAN = "wifisense_occupancy"
        const val NAMA_CHANNEL_HUNIAN = "Pembaruan Deteksi Ruangan"

        const val ID_NOTIF_KONEKSI = 1001
        const val ID_NOTIF_HUNIAN = 1002

        const val JUDUL_TERSAMBUNG = "WiFiSENSE Terhubung"
        const val ISI_TERSAMBUNG = "Aplikasi tersambung ke database Realtime dan siap menerima data sensor."
        const val JUDUL_TERISI = "Perubahan Status Ruangan"
        const val ISI_TERISI = "Sensor mendeteksi perubahan: ruangan terisi (model eksperimental)."
    }
}
