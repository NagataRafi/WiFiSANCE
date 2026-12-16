package com.wifisense.app.notifikasi

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Penyimpanan preferensi aktif/nonaktif notifikasi aplikasi. */
interface PreferensiNotifikasi {
    val aktif: StateFlow<Boolean>
    fun setAktif(nilai: Boolean)
}

/** Implementasi berbasis [android.content.SharedPreferences] dengan nilai bawaan aktif (`true`). */
class SharedPreferencesNotifikasi(context: Context) : PreferensiNotifikasi {
    private val prefs = context.applicationContext.getSharedPreferences(NAMA_PREFS, Context.MODE_PRIVATE)
    private val _aktif = MutableStateFlow(prefs.getBoolean(KUNCI_AKTIF, true))
    override val aktif: StateFlow<Boolean> = _aktif.asStateFlow()

    override fun setAktif(nilai: Boolean) {
        prefs.edit().putBoolean(KUNCI_AKTIF, nilai).apply()
        _aktif.value = nilai
    }

    private companion object {
        const val NAMA_PREFS = "wifisense_prefs"
        const val KUNCI_AKTIF = "notifikasi_aktif"
    }
}

/** Implementasi di memori untuk fallback tanpa Context dan keperluan unit test. */
class PreferensiNotifikasiMemori(awal: Boolean = true) : PreferensiNotifikasi {
    private val _aktif = MutableStateFlow(awal)
    override val aktif: StateFlow<Boolean> = _aktif.asStateFlow()

    override fun setAktif(nilai: Boolean) {
        _aktif.value = nilai
    }
}
