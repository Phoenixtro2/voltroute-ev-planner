package com.voltroute.evplanner.core.data.update

import android.app.Activity
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.voltroute.evplanner.BuildConfig
import java.io.File

/**
 * Downloads a release APK via Android DownloadManager into app-scoped external storage
 * and launches the system package installer through FileProvider, prompting for
 * REQUEST_INSTALL_PACKAGES permission when needed.
 */
object ApkUpdateDownloader {

    fun openReleaseInBrowserOrObtainium(activity: Activity, releaseUrl: String): Boolean {
        return runCatching {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(releaseUrl)))
            true
        }.getOrDefault(false)
    }

    fun startApkDownloadAndInstall(
        activity: Activity,
        downloadUrl: String,
        fileName: String,
        githubToken: String = "",
        onStatus: (String) -> Unit
    ): Long? {
        if (!activity.packageManager.canRequestPackageInstalls()) {
            onStatus("Allow 'Install unknown apps' for VoltRoute EV, then tap Download APK again.")
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${activity.packageName}")
            )
            runCatching { activity.startActivity(settingsIntent) }
            return null
        }

        val dm = activity.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
        if (dm == null) {
            openReleaseInBrowserOrObtainium(activity, downloadUrl)
            return null
        }

        val safeName = fileName.ifBlank { "VoltRouteEV-update.apk" }
        val targetDir = activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        val targetFile = if (targetDir != null) File(targetDir, safeName) else null
        if (targetFile?.exists() == true) {
            targetFile.delete()
        }

        val request = DownloadManager.Request(Uri.parse(downloadUrl))
            .setTitle("Downloading $safeName")
            .setDescription("VoltRoute EV update")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setMimeType("application/vnd.android.package-archive")
            .apply {
                if (githubToken.isNotBlank()) {
                    addRequestHeader("Authorization", "Bearer ${githubToken.trim()}")
                }
                setDestinationInExternalFilesDir(activity, Environment.DIRECTORY_DOWNLOADS, safeName)
            }

        val downloadId = dm.enqueue(request)
        onStatus("Downloading $safeName… installer will open automatically when ready.")

        val appCtx = activity.applicationContext
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val completedId = intent?.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) ?: -1L
                if (completedId != downloadId) return
                runCatching { appCtx.unregisterReceiver(this) }
                if (targetFile != null && targetFile.exists()) {
                    launchApkInstaller(appCtx, targetFile)
                }
            }
        }
        ContextCompat.registerReceiver(
            appCtx,
            receiver,
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
            ContextCompat.RECEIVER_EXPORTED
        )
        return downloadId
    }

    fun launchApkInstaller(context: Context, apkFile: File): Boolean {
        return runCatching {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${BuildConfig.APPLICATION_ID}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
            true
        }.getOrDefault(false)
    }

    fun deviceAbiSummary(): String {
        val abis = Build.SUPPORTED_ABIS.orEmpty().joinToString(", ")
        return abis.ifBlank { "arm64-v8a" }
    }
}
