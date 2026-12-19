package com.example.engines

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class WebFetchResult(
    val success: Boolean,
    val url: String,
    val content: String,
    val error: String? = null
)

class BrowserEngine(private val context: Context) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        return when {
            trimmed.startsWith("https://", ignoreCase = true) ||
                trimmed.startsWith("http://", ignoreCase = true) -> trimmed
            else -> "https://$trimmed"
        }
    }

    fun launchUrl(rawUrl: String): AutomationResult {
        val url = normalizeUrl(rawUrl)
        val uri = Uri.parse(url)
        val scheme = uri.scheme?.lowercase()
        if (scheme != "https" && scheme != "http") {
            return AutomationResult(false, "Blocked unsafe URL scheme: $scheme", engine = "BROWSER")
        }
        return try {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            AutomationResult(true, "Opened $url in browser.", engine = "BROWSER")
        } catch (e: Exception) {
            AutomationResult(false, "Could not open $url: ${e.localizedMessage ?: "No browser available."}", engine = "BROWSER")
        }
    }

    suspend fun fetchReadablePageText(rawUrl: String): WebFetchResult = withContext(Dispatchers.IO) {
        val url = normalizeUrl(rawUrl)
        val uri = Uri.parse(url)
        if (!uri.scheme.equals("https", ignoreCase = true) && !uri.scheme.equals("http", ignoreCase = true)) {
            return@withContext WebFetchResult(false, url, "", "Only HTTP/HTTPS URLs are supported.")
        }
        try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "JarvisAndroidAssistant/1.0")
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext WebFetchResult(
                        false,
                        url,
                        "",
                        "Website returned HTTP ${response.code}."
                    )
                }
                val rawBody = response.body?.string().orEmpty()
                val stripped = rawBody
                    .replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
                    .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
                    .replace(Regex("<[^>]+>"), " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                    .take(8000)
                if (stripped.isBlank()) {
                    WebFetchResult(false, url, "", "No readable text found at $url.")
                } else {
                    WebFetchResult(true, url, stripped)
                }
            }
        } catch (e: Exception) {
            WebFetchResult(false, url, "", "Failed to fetch website: ${e.localizedMessage ?: "Network error."}")
        }
    }
}
