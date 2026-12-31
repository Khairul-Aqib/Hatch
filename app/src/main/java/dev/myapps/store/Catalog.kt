package dev.myapps.store

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import org.json.JSONArray

data class StoreApp(
    val id: String,
    val name: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val size: Long,
    val built: Long,
    val sha256: String,
    val notes: String,
)

/** What is on the phone, compared with what the laptop has. */
data class Installed(val versionName: String, val state: State) {
    enum class State { CURRENT, OUTDATED, NEWER }
}

fun sha256(input: InputStream): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(1 shl 16)
    input.use {
        while (true) {
            val read = it.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

class Catalog(private val context: Context) {
    private val saved = context.getSharedPreferences("catalog", Context.MODE_PRIVATE)
    private val hashes = context.getSharedPreferences("hashes", Context.MODE_PRIVATE)

    fun open(path: String): HttpURLConnection =
        (URL(BuildConfig.STORE_URL + path).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 30000
            check(responseCode == 200) { "The laptop answered $responseCode" }
        }

    fun iconFile(id: String) = File(context.filesDir, "$id.png")

    /** When the laptop was last reached, or 0. */
    val lastSeen: Long get() = saved.getLong("seen", 0)

    fun remembered(): List<StoreApp> = saved.getString("apps", null)?.let(::parse).orEmpty()

    fun fetch(): List<StoreApp> {
        val json = open("/apps.json").inputStream.use { it.readBytes().decodeToString() }
        val apps = parse(json)
        saved.edit().putString("apps", json).putLong("seen", System.currentTimeMillis()).apply()
        apps.forEach { app ->
            runCatching {
                val bytes = open("/icon/${app.id}").inputStream.use { it.readBytes() }
                iconFile(app.id).writeBytes(bytes)
            }
        }
        return apps
    }

    private fun parse(json: String): List<StoreApp> {
        val array = JSONArray(json)
        return List(array.length()) {
            val o = array.getJSONObject(it)
            StoreApp(
                o.getString("id"), o.getString("name"), o.getString("package"), o.getString("versionName"),
                o.getLong("versionCode"), o.getLong("size"), o.getLong("built"), o.getString("sha256"),
                o.optString("notes"),
            )
        }
    }

    private fun info(name: String): PackageInfo? =
        try {
            context.packageManager.getPackageInfo(name, 0)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }

    /** Compares the installed APK byte for byte, so a rebuild counts even with the same version. */
    fun installed(app: StoreApp): Installed? {
        val info = info(app.packageName) ?: return null
        val source = info.applicationInfo?.sourceDir ?: return null
        val key = "${app.packageName}:${info.lastUpdateTime}"
        val hash = hashes.getString(key, null)
            ?: sha256(File(source).inputStream()).also { hashes.edit().putString(key, it).apply() }
        @Suppress("DEPRECATION")
        val code = if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        val state = when {
            hash == app.sha256 -> Installed.State.CURRENT
            code > app.versionCode -> Installed.State.NEWER
            else -> Installed.State.OUTDATED
        }
        return Installed(info.versionName.orEmpty(), state)
    }
}
