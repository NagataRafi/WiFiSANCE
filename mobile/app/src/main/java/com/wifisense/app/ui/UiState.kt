package com.wifisense.app.ui

/** Status tampilan yang dipakai semua layar. */
sealed interface UiState<out T> {
    data object Memuat : UiState<Nothing>
    data class Berhasil<T>(val data: T) : UiState<T>
    data object Kosong : UiState<Nothing>
    data class Gagal(val pesan: String) : UiState<Nothing>
}

/** Pesan error yang aman ditampilkan, tidak pernah kosong. */
fun Throwable.pesanUntukPengguna(): String = message?.takeIf { it.isNotBlank() } ?: "Terjadi kesalahan yang tidak diketahui."
