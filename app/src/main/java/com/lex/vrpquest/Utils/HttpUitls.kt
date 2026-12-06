package com.lex.vrpquest.Utils

import android.content.ContentValues.TAG
import android.util.Log
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import com.lex.vrpquest.Managers.disableSSLCertificateChecking
import com.lex.vrpquest.Managers.enableSSLCertificateChecking
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.buffer
import okio.sink
import org.json.JSONObject
import java.io.File
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL


fun downloadFile(url: String, destinationPath: String, customHeader: String, progress: (Float) -> Unit, IsStopping: MutableState<Boolean> = mutableStateOf(false)): Boolean {
    val file = File(destinationPath)
    file.parentFile?.mkdirs()

    val client = OkHttpClient.Builder()
        .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(90, java.util.concurrent.TimeUnit.SECONDS)
        .writeTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .addNetworkInterceptor { chain ->
            val request = chain.request().newBuilder()
                .header("User-Agent", customHeader)
                .build()
            chain.proceed(request)
        }
        .build()

    var lastError: Exception? = null
    for (attempt in 0 until 3) {
        if (IsStopping.value) return false
        try {
            file.delete()
            val request = Request.Builder().url(url).build()
            client.newCall(request).execute().use { response ->
                Log.i(TAG, response.toString())
                if (!response.isSuccessful) {
                    Log.e(TAG, "Download failed with HTTP ${response.code}: $url")
                    return false
                }

                val body = response.body ?: throw java.io.IOException("Server returned an empty response body")
                val expectedLength = body.contentLength()
                var totalRead = 0L
                body.source().use { source ->
                    file.outputStream().buffered().use { output ->
                        val buffer = okio.Buffer()
                        while (!IsStopping.value) {
                            val read = source.read(buffer, 64L * 1024L)
                            if (read == -1L) break
                            output.write(buffer.readByteArray())
                            totalRead += read
                            if (expectedLength > 0L) {
                                progress((totalRead.toFloat() / expectedLength.toFloat()).coerceIn(0f, 0.99f))
                            }
                        }
                    }
                }

                if (IsStopping.value) {
                    file.delete()
                    return false
                }
                if (expectedLength >= 0L && totalRead != expectedLength) {
                    throw java.io.EOFException("Incomplete download: received $totalRead of $expectedLength bytes")
                }
            }
            progress(1.0F)
            Log.i(TAG, "Download finished: $destinationPath")
            return true
        } catch (e: Exception) {
            lastError = e
            Log.w(TAG, "Download attempt ${attempt + 1}/3 failed for $url", e)
            file.delete()
            if (attempt < 2 && !IsStopping.value) {
                try { Thread.sleep(1000L * (attempt + 1)) } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return false
                }
            }
        }
    }

    Log.e(TAG, "Download failed after 3 attempts: $url", lastError)
    return false
}

fun getUrlFileList(url: String, customHeader: String): String {
    val client = OkHttpClient.Builder()
        .addNetworkInterceptor { chain ->
            val request = chain.request().newBuilder()
                .header("User-Agent", customHeader)
                .url(url)
                .build()
            chain.proceed(request)
        }
        .build()

    val request = Request.Builder().url(url).build()
    val response = client.newCall(request).execute()
    Log.i(TAG, response.toString())
    if (!response.isSuccessful) {
        println("Download failed: ${response.code}")
        return ""
    }

    val result = response.body!!.string()
    response.body!!.close()
    println(result)
    return result
}

fun getUrlFileSize(url: String, customHeader: String): Long {
    val client = OkHttpClient.Builder()
        .addNetworkInterceptor { chain ->
            val request = chain.request().newBuilder()
                .header("User-Agent", customHeader)
                .url(url)
                .build()
            chain.proceed(request)
        }
        .build()

    val request = Request.Builder().url(url).build()
    val response = client.newCall(request).execute()
    Log.i(TAG, response.toString())
    if (!response.isSuccessful) {
        println("Download failed: ${response.code}")
        return 0
    }

    val result = response.body!!.contentLength()
    response.body!!.close()
    return result
}

fun getUrlFileSizeDir(url: String, customHeader: String): List<String>  {
    val client = OkHttpClient.Builder()
        .addNetworkInterceptor { chain ->
            val request = chain.request().newBuilder()
                .header("User-Agent", customHeader)
                .url(url)
                .build()
            chain.proceed(request)
        }
        .build()

    val request = Request.Builder().url(url).build()
    val response = client.newCall(request).execute()
    Log.i(TAG, response.toString())
    if (!response.isSuccessful) {
        println("Download failed: ${response.code}")
        return listOf()
    }

    val result = response.body!!.string()
    response.body!!.close()

    println(result)
    val regex = "<a href=\"([^\"]+)\">[^<]+</a>".toRegex()
    val matches = regex.findAll(result)

    return matches.drop(1).map { it.groupValues[1] }.toList()
}


fun postMetrics(packageName: String, versionCode: String): String {
    val apiUrl = "https://api.vrpirates.wiki/metrics/add"
    val token = "dnJwcXVlc3Q6ZmZtQmg4cEhlb0VLajU1NTgxcmNWSXZv"

    disableSSLCertificateChecking()
    val url = URL(apiUrl)
    val connection = url.openConnection() as HttpURLConnection
    try {
        // Setup the connection
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.doInput = true

        // Set headers
        connection.setRequestProperty("Authorization", token)
        connection.setRequestProperty("Origin", "vrpquest")
        connection.setRequestProperty("Content-Type", "application/json")

        // Create JSON body
        val requestBody = JSONObject().apply {
            put("packagename", packageName)
            put("versioncode", versionCode)
        }

        // Write the body
        OutputStreamWriter(connection.outputStream).use { writer ->
            writer.write(requestBody.toString())
            writer.flush()
        }

        // Read the response
        return if (connection.responseCode in 200..299) {
            connection.inputStream.bufferedReader().use { it.readText() }
        } else {
            val errorResponse = connection.errorStream.bufferedReader().use { it.readText() }
            throw Exception("HTTP ${connection.responseCode}: $errorResponse")
        }
    } finally {
        connection.disconnect()
        enableSSLCertificateChecking()
    }
}