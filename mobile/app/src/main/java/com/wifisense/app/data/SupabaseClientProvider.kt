package com.wifisense.app.data

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.serializer.KotlinXSerializer
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.serialization.json.Json

/**
 * Penyedia konfigurasi [SupabaseClient] terpusat untuk seluruh aplikasi.
 *
 * Menggunakan Publishable Key (bukan Secret/Service Role Key) serta mengaktifkan
 * [Auth] (dengan penyimpanan sesi lokal aman bawaan `SettingsSessionManager`),
 * [Postgrest], dan [Realtime].
 */
class SupabaseClientProvider(
    private val url: String,
    private val publishableKey: String,
) {
    val konfigurasiValid: Boolean
        get() = konfigurasiTersedia(url, publishableKey)

    val client: SupabaseClient by lazy {
        require(konfigurasiValid) {
            "Konfigurasi Supabase belum valid. Periksa SUPABASE_URL dan SUPABASE_PUBLISHABLE_KEY di local.properties."
        }
        createSupabaseClient(url.trim(), publishableKey.trim()) {
            httpEngine = OkHttp.create()
            defaultSerializer = KotlinXSerializer(
                Json {
                    ignoreUnknownKeys = true
                    coerceInputValues = true
                },
            )
            install(Auth)
            install(Postgrest)
            install(Realtime)
        }
    }

    companion object {
        fun konfigurasiTersedia(url: String, key: String): Boolean {
            val u = url.trim()
            val k = key.trim()
            return u.startsWith("https://") && k.isNotBlank() && !u.contains("PROYEK-ANDA")
        }
    }
}
