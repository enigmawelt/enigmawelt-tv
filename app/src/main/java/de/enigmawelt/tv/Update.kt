package de.enigmawelt.tv

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Request
import java.io.File
import java.io.IOException

/** Liegt bei jedem GitHub-Release neben der APK (erzeugt von `release.sh`). */
const val UPDATE_URL = "https://github.com/enigmawelt/enigmawelt-tv/releases/latest/download/version.json"

@Serializable
data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apk: String,
    val notes: String = "",
)

/**
 * Update-Prüfung: Versionsdatei vom neuesten GitHub-Release lesen, neuere APK herunterladen
 * und den System-Installer starten. Debug-Builds prüfen nur, wenn in files/update_url eine
 * Test-Adresse steht (sonst würden sie die Release-App anbieten).
 */
object Updater {
    private val json = Json { ignoreUnknownKeys = true }

    private fun isDebug(context: Context) = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    private fun checkUrl(context: Context): String? {
        val test = File(context.filesDir, "update_url").takeIf { it.exists() }?.readText()?.trim()?.ifEmpty { null }
        return if (isDebug(context)) test else UPDATE_URL
    }

    /** Neuere Version oder null (auch bei Fehlern – die Prüfung soll nie stören). */
    suspend fun check(context: Context): UpdateInfo? = withContext(Dispatchers.IO) {
        val url = checkUrl(context) ?: return@withContext null
        try {
            val body = FeedRepository.http.newCall(Request.Builder().url(url).build()).execute().use {
                if (!it.isSuccessful) return@withContext null
                it.body.string()
            }
            json.decodeFromString<UpdateInfo>(body).takeIf { it.versionCode > BuildConfig.VERSION_CODE }
        } catch (_: Exception) {
            null
        }
    }

    /** Darf die App Pakete installieren? (Einstellung „Unbekannte Apps installieren“) */
    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    /** Öffnet die Einstellung „Unbekannte Apps installieren“ für Enigmawelt. */
    fun openInstallSettings(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    /** Lädt die APK nach cache/updates/ herunter; [onProgress] bekommt 0..100 (oder -1, wenn Größe unbekannt). */
    suspend fun download(context: Context, info: UpdateInfo, onProgress: (Int) -> Unit): File =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }   // alte Downloads weg
            val file = File(dir, "enigmawelt-tv-${info.versionName}.apk")
            FeedRepository.http.newCall(Request.Builder().url(info.apk).build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val total = response.body.contentLength()
                response.body.byteStream().use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var done = 0L
                        var last = -2
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            done += n
                            val percent = if (total > 0) (done * 100 / total).toInt() else -1
                            if (percent != last) { last = percent; onProgress(percent) }
                        }
                    }
                }
            }
            file
        }

    /** System-Installer für die heruntergeladene APK öffnen. */
    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
