package com.voltroute.evplanner.core.data.update

import com.voltroute.evplanner.BuildConfig
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class VersionMetadataJson(
    val versionName: String = "",
    val versionCode: Int = 0,
    val apkName: String = "",
    val notes: String = ""
)

@Serializable
data class ReleaseUpdateInfo(
    val latestVersionName: String,
    val latestVersionCode: Int,
    val releaseTag: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val apkFileName: String?,
    val isUpdateAvailable: Boolean,
    val checkedAtEpochMs: Long
)

interface UpdateCheckerRepository {
    suspend fun checkForUpdate(
        repoSlug: String,
        githubToken: String = "",
        currentVersionName: String = BuildConfig.VERSION_NAME,
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Result<ReleaseUpdateInfo>
}

@Serializable
private data class GitHubReleaseResponse(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val body: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val assets: List<GitHubReleaseAsset> = emptyList()
)

@Serializable
private data class GitHubReleaseAsset(
    val name: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = ""
)

class GitHubUpdateCheckerRepository(
    private val httpClient: HttpClient
) : UpdateCheckerRepository {

    companion object {
        const val AUTO_CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L
        private const val USER_AGENT = "VoltRouteEV/${BuildConfig.VERSION_NAME} (Android Update Checker)"

        fun isNewerSemVer(remoteVersion: String, currentVersion: String): Boolean {
            val remoteParts = parseSemVer(remoteVersion)
            val currentParts = parseSemVer(currentVersion)
            for (i in 0 until 3) {
                if (remoteParts[i] != currentParts[i]) {
                    return remoteParts[i] > currentParts[i]
                }
            }
            return false
        }

        private fun parseSemVer(raw: String): List<Int> {
            val cleaned = raw.trim().removePrefix("v").removePrefix("V").substringBefore("-")
            val tokens = cleaned.split(".")
            return listOf(
                tokens.getOrNull(0)?.toIntOrNull() ?: 0,
                tokens.getOrNull(1)?.toIntOrNull() ?: 0,
                tokens.getOrNull(2)?.toIntOrNull() ?: 0
            )
        }
    }

    override suspend fun checkForUpdate(
        repoSlug: String,
        githubToken: String,
        currentVersionName: String,
        currentVersionCode: Int,
        nowEpochMs: Long
    ): Result<ReleaseUpdateInfo> = runCatching {
        val cleanSlug = repoSlug.trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .trim('/')
            .ifBlank { BuildConfig.DEFAULT_GITHUB_REPO }

        val release: GitHubReleaseResponse = httpClient.get(
            "https://api.github.com/repos/$cleanSlug/releases/latest"
        ) {
            header("Accept", "application/vnd.github+json")
            header("User-Agent", USER_AGENT)
            if (githubToken.isNotBlank()) {
                header("Authorization", "Bearer ${githubToken.trim()}")
            }
        }.body()

        val apkAsset = release.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
        val versionJsonAsset = release.assets.firstOrNull { it.name.equals("version.json", ignoreCase = true) }

        val remoteMeta = if (versionJsonAsset != null) {
            runCatching {
                httpClient.get(versionJsonAsset.browserDownloadUrl) {
                    header("User-Agent", USER_AGENT)
                    if (githubToken.isNotBlank()) {
                        header("Authorization", "Bearer ${githubToken.trim()}")
                    }
                }.body<VersionMetadataJson>()
            }.getOrNull()
        } else {
            null
        }

        val latestVersionName = remoteMeta?.versionName?.ifBlank { null }
            ?: release.tagName.removePrefix("v").removePrefix("V").ifBlank { currentVersionName }
        val latestVersionCode = remoteMeta?.versionCode ?: 0
        val notes = remoteMeta?.notes?.ifBlank { null } ?: release.body.trim().ifBlank { "Bug fixes and improvements." }

        val isNewer = when {
            latestVersionCode > 0 -> latestVersionCode > currentVersionCode ||
                isNewerSemVer(latestVersionName, currentVersionName)
            else -> isNewerSemVer(latestVersionName, currentVersionName)
        }

        ReleaseUpdateInfo(
            latestVersionName = latestVersionName,
            latestVersionCode = latestVersionCode,
            releaseTag = release.tagName.ifBlank { "v$latestVersionName" },
            releaseNotes = notes,
            htmlUrl = release.htmlUrl.ifBlank { "https://github.com/$cleanSlug/releases/latest" },
            apkDownloadUrl = apkAsset?.browserDownloadUrl,
            apkFileName = apkAsset?.name ?: remoteMeta?.apkName?.ifBlank { null },
            isUpdateAvailable = isNewer,
            checkedAtEpochMs = nowEpochMs
        )
    }
}
