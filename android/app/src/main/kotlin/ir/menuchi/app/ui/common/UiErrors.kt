package ir.menuchi.app.ui.common

import android.database.sqlite.SQLiteException
import ir.menuchi.app.R
import java.io.IOException

/**
 * Maps low-level failures to human-friendly, localized messages. Every mutation
 * in the app funnels failures through here so a database or storage problem
 * surfaces as a snackbar instead of crashing the app.
 */
object UiErrors {

    fun resFor(throwable: Throwable): Int = when (throwable) {
        is SQLiteException -> R.string.error_duplicate_name
        is IOException -> R.string.error_storage
        else -> R.string.error_save_failed
    }
}
