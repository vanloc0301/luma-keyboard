package dev.luma.keyboard.translation

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

enum class OnlineTranslationProvider(val label: String) {
    GOOGLE("Google Cloud Translation"),
    MICROSOFT("Microsoft Translator (Azure)")
}

class OnlineTranslationCredentials(
    val provider: OnlineTranslationProvider,
    val key: String,
    val region: String
)

interface OnlineTranslator {
    fun available(): Boolean
    suspend fun translate(credentials: OnlineTranslationCredentials, source: String, target: String, text: String): String
}

class OnlineTranslationException(val status: Int) : IOException("Translation request failed with HTTP $status")

class CloudTranslator(context: Context) : OnlineTranslator {
    private val app = context.applicationContext

    override fun available(): Boolean {
        val manager = app.getSystemService(ConnectivityManager::class.java) ?: return false
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    override suspend fun translate(
        credentials: OnlineTranslationCredentials, source: String, target: String, text: String
    ): String = runInterruptible(Dispatchers.IO) {
        require(text.length <= TranslationDraft.LIMIT)
        require(TranslationLanguages.known(source) && TranslationLanguages.known(target))
        if (!available()) throw IOException("Internet connection unavailable")

        val provider = credentials.provider
        val request = translationRequest(provider, source, target, text)
        val connection = URL(request.url).openConnection() as HttpsURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 4_000
            connection.readTimeout = 6_000
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            when (provider) {
                OnlineTranslationProvider.GOOGLE -> {
                    connection.setRequestProperty("X-Goog-Api-Key", credentials.key)
                    connection.setRequestProperty("X-Android-Package", app.packageName)
                    certificateSha1?.let { connection.setRequestProperty("X-Android-Cert", it) }
                }
                OnlineTranslationProvider.MICROSOFT -> {
                    connection.setRequestProperty("Ocp-Apim-Subscription-Key", credentials.key)
                    if (credentials.region.isNotBlank()) {
                        connection.setRequestProperty("Ocp-Apim-Subscription-Region", credentials.region)
                    }
                }
            }
            val bytes = request.body.toByteArray(Charsets.UTF_8)
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.outputStream.use { it.write(bytes) }
            val status = connection.responseCode
            if (status !in 200..299) throw OnlineTranslationException(status)
            val response = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            translationText(provider, response)
        } finally {
            connection.disconnect()
        }
    }

    // Preserve support for Android-restricted API keys as in Luma upstream.
    private val certificateSha1 by lazy { runCatching { signingSha1() }.getOrNull() }

    @Suppress("DEPRECATION")
    private fun signingSha1(): String? {
        val manager = app.packageManager
        val signatures = if (Build.VERSION.SDK_INT >= 28) {
            manager.getPackageInfo(app.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners
        } else {
            manager.getPackageInfo(app.packageName, PackageManager.GET_SIGNATURES).signatures
        }
        val certificate = signatures?.firstOrNull() ?: return null
        return MessageDigest.getInstance("SHA-1").digest(certificate.toByteArray())
            .joinToString("") { "%02X".format(it) }
    }
}

internal class TranslationRequest(val url: String, val body: String)

internal fun translationRequest(
    provider: OnlineTranslationProvider, source: String, target: String, text: String
): TranslationRequest = when (provider) {
    OnlineTranslationProvider.GOOGLE -> TranslationRequest(
        "https://translation.googleapis.com/language/translate/v2",
        JSONObject().put("q", text).put("format", "text")
            .put("source", googleLanguage(source)).put("target", googleLanguage(target)).toString()
    )
    OnlineTranslationProvider.MICROSOFT -> TranslationRequest(
        "https://api.cognitive.microsofttranslator.com/translate?api-version=3.0" +
            "&from=${microsoftLanguage(source)}&to=${microsoftLanguage(target)}",
        JSONArray().put(JSONObject().put("Text", text)).toString()
    )
}

internal fun translationText(provider: OnlineTranslationProvider, response: String): String = when (provider) {
    OnlineTranslationProvider.GOOGLE -> JSONObject(response).getJSONObject("data")
        .getJSONArray("translations").getJSONObject(0).getString("translatedText")
    OnlineTranslationProvider.MICROSOFT -> JSONArray(response).getJSONObject(0)
        .getJSONArray("translations").getJSONObject(0).getString("text")
}

private fun googleLanguage(code: String) = if (code == "he") "iw" else code

private fun microsoftLanguage(code: String) = when (code) {
    "zh" -> "zh-Hans"
    "tl" -> "fil"
    "no" -> "nb"
    else -> code
}
