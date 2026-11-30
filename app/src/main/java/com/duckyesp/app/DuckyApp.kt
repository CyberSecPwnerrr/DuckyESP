package com.duckyesp.app

import android.app.Application

class DuckyApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
