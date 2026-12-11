/*
 * FM1 Mix: the news of a new version (0.88.1). The app asks GitHub, the releases' page of its own edition, what the
 * latest version is (nothing else is sent: a plain read of a public page). When it is newer, a window says so when the
 * app opens, and a notification does the same when the app is closed (a small job of the system, every 12 hours, on
 * a network). Off in the settings; nothing is installed by itself: the notification opens the page to download from.
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */
package app.fm1mix

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object Updates {
    class Info(val version: String, val page: String, val notes: String)

    private const val CHANNEL = "updates"
    private const val JOB = 7101

    /** where this edition's releases are ("" : none known, nothing is checked) */
    fun repo() = Edition.UPDATE_REPO
    fun apkUrl() = "https://github.com/${repo()}/releases/latest/download/fm1mix.apk"
    fun enabled(ctx: Context) = ctx.getSharedPreferences("fm1mix", Context.MODE_PRIVATE).getBoolean("updatesOn", true)

    private fun parts(v: String) = v.trim().removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }

    /** is version [a] newer than [b] (0.88.1 > 0.88.0; a "-scenes" or "-beta" tail is not compared) */
    fun newer(a: String, b: String): Boolean {
        val x = parts(a); val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val p = x.getOrElse(i) { 0 }; val q = y.getOrElse(i) { 0 }
            if (p != q) return p > q
        }
        return false
    }

    /** the latest release (blocking: not on the screen's thread), null when there is none or no network */
    fun fetch(): Info? = runCatching {
        if (repo().isEmpty()) return null
        val c = URL("https://api.github.com/repos/${repo()}/releases/latest").openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "FM1Mix/$APP_VERSION")
        try {
            if (c.responseCode != 200) return null
            val o = JSONObject(c.inputStream.bufferedReader().readText())
            Info(o.optString("tag_name").removePrefix("v"), o.optString("html_url"), o.optString("body"))
        } finally { c.disconnect() }
    }.getOrNull()

    /** the background job on (every 12 hours) or off; the system keeps it, even after a restart of the phone */
    fun schedule(ctx: Context, on: Boolean) {
        val js = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
        if (!on || repo().isEmpty()) { js.cancel(JOB); return }
        if (js.getPendingJob(JOB) != null) return
        js.schedule(JobInfo.Builder(JOB, ComponentName(ctx, UpdateJob::class.java))
            .setPeriodic(12L * 3600_000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build())
    }

    /** a notification for [i], once per version */
    fun notifyNew(ctx: Context, i: Info) {
        val prefs = ctx.getSharedPreferences("fm1mix", Context.MODE_PRIVATE)
        if (prefs.getString("updNotified", null) == i.version || prefs.getString("updSkip", null) == i.version) return
        if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, tr("Nouvelle version", "New version"), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(ctx, 0, Intent(Intent.ACTION_VIEW, Uri.parse(i.page.ifEmpty { "https://github.com/${repo()}/releases/latest" })),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(ctx, CHANNEL) else @Suppress("DEPRECATION") Notification.Builder(ctx))
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(tr("FM1 Mix ${i.version} est disponible", "FM1 Mix ${i.version} is available"))
            .setContentText(tr("Touche pour ouvrir la page de téléchargement", "Tap to open the download page"))
            .setContentIntent(open).setAutoCancel(true).build()
        nm.notify(JOB, n)
        prefs.edit().putString("updNotified", i.version).apply()
    }
}

/** the system's periodic check (see [Updates.schedule]) */
class UpdateJob : JobService() {
    override fun onStartJob(p: JobParameters): Boolean {
        if (!Updates.enabled(this)) { jobFinished(p, false); return false }
        Thread {
            val i = Updates.fetch()
            if (i != null && Updates.newer(i.version, APP_VERSION)) Updates.notifyNew(applicationContext, i)
            jobFinished(p, false)
        }.start()
        return true
    }
    override fun onStopJob(p: JobParameters) = true
}
