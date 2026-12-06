package com.lex.vrpquest.Managers

import android.content.Context
import com.lex.vrpquest.Utils.downloadFile
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import java.io.File
import java.net.URL
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

private fun readRemoteTextWithRetry(url: String): String {
    val client = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).retryOnConnectionFailure(true).build()
    var last: Exception? = null
    repeat(3) { attempt ->
        try {
            client.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
                if (!response.isSuccessful) throw java.io.IOException("HTTP ${response.code} from $url")
                return response.body?.string() ?: throw java.io.IOException("Empty response from $url")
            }
        } catch (e: Exception) { last = e; if (attempt < 2) Thread.sleep(800L * (attempt + 1)) }
    }
    throw java.io.IOException("Unable to read $url after 3 attempts", last)
}

val RawGitHubUrl = "https://raw.githubusercontent.com/metalex201/VRPquestRelease"
val GitHubUrl = "https://github.com/metalex201/VRPquestRelease"
var newestVersion = ""

suspend fun IfUpdateAvailable(context : Context) : Boolean {
    var isUpdateAvailable = false
    val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
    val checker = GlobalScope.launch {
        val localVersion = packageInfo.versionName
        try {
            newestVersion = readRemoteTextWithRetry(RawGitHubUrl + "/refs/heads/main/version")
            println(localVersion.toString())
            println(newestVersion.toString())
            if (localVersion.toString().trim() != newestVersion.toString().trim()) isUpdateAvailable = true
        } catch (e: Exception) {
            android.util.Log.w("VRPQuest", "Update check failed; continuing with installed version", e)
            isUpdateAvailable = false
        }
    }
    checker.join()
    return isUpdateAvailable
}

fun installUpdate(context: Context, progress:(Float) -> Unit, close:() -> Unit) {
    val externalFilesDir = context.getExternalFilesDir(null)?.absolutePath.toString()
    downloadFile(GitHubUrl + "/releases/latest/download/VRPquest.apk",
        "$externalFilesDir/update.apk",
        "rclone/v69",
        progress
    )
    close()
    installApk(context, File("$externalFilesDir/update.apk"))
}