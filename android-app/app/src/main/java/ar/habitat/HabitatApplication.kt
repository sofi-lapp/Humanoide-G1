package ar.habitat

import android.app.Application
import ar.habitat.di.AppContainer

class HabitatApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
