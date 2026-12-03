package ir.menuchi.app

import android.app.Application
import ir.menuchi.app.di.AppContainer

class MenuchiApplication : Application() {

    val appContainer: AppContainer by lazy { AppContainer(this) }
}
