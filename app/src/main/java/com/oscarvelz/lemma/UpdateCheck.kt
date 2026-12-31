package com.oscarvelz.lemma

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * The update watch (1.9.40, Oscar's order of 2026-12-29): Lemma
 * holds the Internet permission for this one purpose and no other.
 * When the app opens, and at most once every twelve hours, it reads
 * the newest release of its own repository; if that release is
 * newer than the installed version, Home carries the news with a
 * door that downloads the file and hands it to the system
 * installer, and a notification says so once. The last tap is the
 * person's, in the system's own installer: Android gives no app
 * the power to install in silence, and Lemma does not pretend
 * otherwise. The engine never touches the network; only this
 * visible app does, and it sends nothing out: no phrase, no
 * setting, no identifier leaves the phone. A failed look on
 * opening is silent and is tried again on the next one; a look the
 * person asked for answers whether it could be made.
 */
object UpdateCheck {
    private const val API = "https://api.github.com/repos/Oscarvelz/Lemma/releases/latest"
    private const val CHANNEL = "lemma_updates"
    private val main = Handler(Looper.getMainLooper())

    fun installedName(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
    } catch (_: Exception) { "" }

    /** True when [a] is a strictly newer dotted version than [b]. */
    fun newer(a: String, b: String): Boolean {
        val pa = a.split(".").map { it.toIntOrNull() ?: 0 }
        val pb = b.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val x = pa.getOrElse(i) { 0 }
            val y = pb.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** Look, honouring the switch and the twelve-hour throttle. */
    fun maybe(ctx: Context, done: (() -> Unit)? = null) {
        val prefs = Prefs(ctx)
        if (!prefs.updateCheck) { done?.invoke(); return }
        if (System.currentTimeMillis() - prefs.updateCheckedAt < 12 * 60 * 60 * 1000L) { done?.invoke(); return }
        look(ctx) { done?.invoke() }
    }

    /** Look now, whatever the clock says (the Settings door). The
     *  answer says whether the look reached the repository at all. */
    fun now(ctx: Context, done: (Boolean) -> Unit) = look(ctx, done)

    private fun look(ctx: Context, done: (Boolean) -> Unit) {
        val app = ctx.applicationContext
        Thread {
            val prefs = Prefs(app)
            var reached = false
            try {
                val conn = URL(API).openConnection() as HttpURLConnection
                conn.connectTimeout = 6000
                conn.readTimeout = 6000
                conn.setRequestProperty("User-Agent", "Lemma")
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                val body = conn.inputStream.bufferedReader().readText()
                conn.disconnect()
                val assets = JSONObject(body).getJSONArray("assets")
                var name = ""
                var url = ""
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    val n = a.getString("name")
                    if (n.startsWith("Lemma-") && n.endsWith(".apk")) {
                        name = n.removePrefix("Lemma-").removeSuffix(".apk")
                        url = a.getString("browser_download_url")
                        break
                    }
                }
                if (name.isNotEmpty() && newer(name, installedName(app))) {
                    prefs.updateName = name
                    prefs.updateUrl = url
                    if (prefs.updateNotifiedName != name) {
                        prefs.updateNotifiedName = name
                        notify(app, name)
                    }
                } else {
                    prefs.updateName = ""
                    prefs.updateUrl = ""
                }
                // Only a look that arrived starts the twelve hours.
                prefs.updateCheckedAt = System.currentTimeMillis()
                reached = true
            } catch (_: Exception) {
                // A failed look breaks nothing.
            }
            main.post { done(reached) }
        }.start()
    }

    private fun notify(ctx: Context, name: String) {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, "Versiones nuevas de Lemma", NotificationManager.IMPORTANCE_DEFAULT)
                )
            }
            val intent = Intent(ctx, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val pi = PendingIntent.getActivity(
                ctx, 7, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val n = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_medallion)
                .setContentTitle("Lemma $name está listo")
                .setContentText("Hay una versión nueva de Lemma. Toca para abrir la app e instalarla.")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            nm.notify(7001, n)
        } catch (_: Exception) { }
    }

    /** Download the found release and hand it to the system installer. */
    fun downloadAndInstall(ctx: Context, done: (Boolean) -> Unit) {
        val prefs = Prefs(ctx)
        val url = prefs.updateUrl
        val name = prefs.updateName
        if (url.isEmpty() || name.isEmpty()) { done(false); return }
        val app = ctx.applicationContext
        Thread {
            var ok = false
            try {
                val dir = File(app.cacheDir, "updates").apply { mkdirs() }
                val file = File(dir, "Lemma-$name.apk")
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout = 8000
                conn.readTimeout = 30000
                conn.setRequestProperty("User-Agent", "Lemma")
                conn.inputStream.use { input ->
                    file.outputStream().use { output -> input.copyTo(output) }
                }
                conn.disconnect()
                if (file.length() > 100_000) {
                    val uri = FileProvider.getUriForFile(app, "com.oscarvelz.lemma.files", file)
                    val intent = Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    app.startActivity(intent)
                    ok = true
                }
            } catch (_: Exception) { ok = false }
            main.post { done(ok) }
        }.start()
    }
}
