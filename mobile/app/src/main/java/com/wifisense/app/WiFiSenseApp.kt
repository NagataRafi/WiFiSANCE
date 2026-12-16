package com.wifisense.app

import android.app.Application

/** Kelas Application yang menyimpan satu [AppContainer] untuk seluruh aplikasi. */
class WiFiSenseApp : Application() {
    val container: AppContainer by lazy { AppContainer(applicationContext = this) }
}
