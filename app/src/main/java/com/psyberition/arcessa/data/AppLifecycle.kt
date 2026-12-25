package com.psyberition.arcessa.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.psyberition.arcessa.MainActivity
import java.io.File

/**
 * Full restarts of Arcessa (Settings > System > Reload app and Factory reset).
 */
object AppLifecycle {
    private const val RESTART_DELAY_MS = 250L

    /**
     * Restarts the whole app in a fresh process, like a force stop and reopen. The relaunch is
     * scheduled with AlarmManager so it happens after this process has ended; starting the activity
     * directly and then exiting would kill the new activity along with the old process.
     *
     * The intent is a plain explicit MAIN intent to [MainActivity] with
     * FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TASK, which clears the old task and starts fresh.
     * If Arcessa is the default home app, the system also brings the home screen back by itself.
     */
    fun restart(context: Context) {
        val app = context.applicationContext
        val intent = Intent(app, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val pending = PendingIntent.getActivity(
            app, 0, intent,
            PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        app.getSystemService(AlarmManager::class.java)
            .set(AlarmManager.RTC, System.currentTimeMillis() + RESTART_DELAY_MS, pending)
        Runtime.getRuntime().exit(0)
    }
}

/**
 * Factory reset: deletes everything the app has stored so the next start is exactly like a fresh
 * install. Works on directories, so storage added later is covered without listing keys.
 */
object FactoryReset {
    /** The only entry of the data directory that is not user data: the extracted native libraries. */
    private val KEEP = setOf("lib")

    /**
     * Deletes every entry in the app's data directory ([dataDir], normally
     * `applicationInfo.dataDir`) except `lib`: shared_prefs (settings, history, favorites, tags,
     * renames, links, search apps, updater state), databases, files (including DataStore),
     * no_backup, cache, code_cache, app_webview and anything else. Also deletes the contents of
     * any [externalDirs] (external files and cache). System permissions are left alone.
     *
     * Returns true if nothing that should be deleted is left.
     */
    fun wipe(dataDir: File, externalDirs: List<File?> = emptyList()): Boolean {
        var ok = true
        dataDir.listFiles()?.forEach { child ->
            if (child.name !in KEEP && !child.deleteRecursively()) ok = false
        }
        externalDirs.filterNotNull().forEach { dir ->
            dir.listFiles()?.forEach { child -> if (!child.deleteRecursively()) ok = false }
        }
        return ok
    }

    /** Wipes all of this app's stored data. */
    fun wipeAll(context: Context): Boolean {
        val app = context.applicationContext
        val dataDir = File(app.applicationInfo.dataDir)
        val external = app.getExternalFilesDirs(null).orEmpty().toList() +
            app.externalCacheDirs.orEmpty().toList() +
            listOfNotNull(app.externalCacheDir)
        val ok = wipe(dataDir, external)
        // The package keeps its update time after a reset, so an updated install would otherwise look
        // like an old install that never chose a Home mode (History) on the next start (#200). Leave a
        // marker, as a plain file rather than a preference (the cached preferences could be written back),
        // so that start is treated as a new install.
        markFreshStart(dataDir)
        return ok
    }

    private const val FRESH_START_MARKER = "factory_reset_fresh"

    /** Records that the next start follows a factory reset. */
    fun markFreshStart(dataDir: File): Boolean =
        runCatching { dataDir.mkdirs(); File(dataDir, FRESH_START_MARKER).createNewFile() || File(dataDir, FRESH_START_MARKER).isFile }
            .getOrDefault(false)

    /** True once after a factory reset: reads and removes the marker. */
    fun consumeFreshStart(dataDir: File): Boolean {
        val marker = File(dataDir, FRESH_START_MARKER)
        return marker.exists() && marker.delete()
    }
}
