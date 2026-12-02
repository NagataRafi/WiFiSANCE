package com.wifisense.app

import com.wifisense.app.data.DemoRepository
import com.wifisense.app.data.DeteksiRepository
import com.wifisense.app.data.SupabaseRepository

/**
 * Wadah dependency manual (pengganti Hilt). Dibuat sekali di [WiFiSenseApp].
 * Jika URL atau key Supabase kosong, aplikasi otomatis memakai Mode Demo.
 */
class AppContainer(supabaseUrl: String = BuildConfig.SUPABASE_URL, supabaseKey: String = BuildConfig.SUPABASE_ANON_KEY) {

    val repository: DeteksiRepository =
        if (supabaseUrl.isBlank() || supabaseKey.isBlank()) DemoRepository() else SupabaseRepository(supabaseUrl, supabaseKey)

    val versiAplikasi: String = BuildConfig.VERSION_NAME
}
