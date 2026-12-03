package ir.menuchi.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import ir.menuchi.core.designsystem.ui.theme.MenuchiTheme
import ir.menuchi.app.navigation.MenuchiApp

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        val container = (application as MenuchiApplication).appContainer
        setContent {
            MenuchiTheme {
                MenuchiApp(container)
            }
        }
    }
}
