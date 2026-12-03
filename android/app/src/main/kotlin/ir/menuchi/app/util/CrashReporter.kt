package ir.menuchi.app.util

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Writes every uncaught exception to a small, user-readable report in app-private
 * storage before the system handles the crash. Reports help diagnose the real
 * cause of crashes on devices where Logcat is not available.
 *
 * The default (system) handler is always invoked afterwards, so crash dialogs,
 * ANR reporting and Play-vitals keep working unchanged.
 */
object CrashReporter {

    private const val MAX_REPORTS = 5
    private const val MAX_STACK_FRAMES = 220

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { writeReport(appContext, thread, throwable) }
            previous?.uncaughtException(thread, throwable)
        }
    }

    /** Directory that holds the crash reports (app-private, never uploaded). */
    fun reportsDirectory(context: Context): File =
        File(context.applicationContext.filesDir, "crash-reports")

    /** Most recent crash report, or null when the app never crashed. */
    fun latestReport(context: Context): File? =
        reportsDirectory(context).listFiles()?.filter { it.isFile }?.maxByOrNull { it.lastModified() }

    private fun writeReport(context: Context, thread: Thread, throwable: Throwable) {
        val directory = reportsDirectory(context).apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(directory, "crash-$stamp.txt")
        val stack = StringWriter()
        throwable.printStackTrace(PrintWriter(stack))
        file.writeText(
            buildString {
                appendLine("MENUCHI crash report — $stamp")
                appendLine("thread      : ${thread.name}")
                appendLine("device      : ${Build.MANUFACTURER} ${Build.MODEL} (API ${Build.VERSION.SDK_INT})")
                appendLine("app version : ${appVersion(context)}")
                appendLine("exception   : ${throwable.javaClass.name}")
                appendLine("message     : ${throwable.message.orEmpty()}")
                appendLine()
                append(stack.toString().take(MAX_STACK_FRAMES * 200))
            },
            Charsets.UTF_8,
        )
        // Keep only the newest reports so the folder never grows unbounded.
        directory.listFiles()
            ?.filter { it.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(MAX_REPORTS)
            ?.forEach { it.delete() }
    }

    private fun appVersion(context: Context): String = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        info.versionName ?: "?"
    }.getOrDefault("?")
}
