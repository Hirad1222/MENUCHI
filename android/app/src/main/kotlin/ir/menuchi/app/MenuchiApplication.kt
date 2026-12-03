package ir.menuchi.app

import android.app.Application
import ir.menuchi.app.di.AppContainer
import ir.menuchi.app.util.CrashReporter

class MenuchiApplication : Application() {

    val appContainer: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        // Every uncaught exception is written to a local report before the
        // system crash flow runs, so crashes on user devices stay diagnosable.
        CrashReporter.install(this)
    }
}
