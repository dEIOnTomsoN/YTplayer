package com.privatestream.app.data.remote

import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.Request as OkHttpRequest
import org.schabi.newpipe.extractor.downloader.Request as ExtractorRequest

/**
 * Bridges NewPipeExtractor's [Downloader] to OkHttp.
 *
 * The extractor sets its own per-client headers (User-Agent, Accept-Language, cookies...),
 * which override the default User-Agent below.
 */
@Singleton
class OkHttpDownloader @Inject constructor(
    private val client: OkHttpClient
) : Downloader() {

    @Throws(IOException::class, ReCaptchaException::class)
    override fun execute(request: ExtractorRequest): Response {
        val method = request.httpMethod()
        val url = request.url()
        val headers = request.headers()
        val data = request.dataToSend()

        val body = when {
            data != null -> data.toRequestBody()
            requiresBody(method) -> ByteArray(0).toRequestBody()
            else -> null
        }

        val builder = OkHttpRequest.Builder()
            .method(method, body)
            .url(url)
            .header("User-Agent", DEFAULT_USER_AGENT)

        for ((name, values) in headers) {
            // Extractor-supplied headers win over our defaults.
            builder.removeHeader(name)
            for (value in values) builder.addHeader(name, value)
        }

        return client.newCall(builder.build()).execute().use { response ->
            if (response.code == 429) {
                throw ReCaptchaException("reCaptcha challenge requested", url)
            }
            Response(
                response.code,
                response.message,
                response.headers.toMultimap(),
                response.body?.string().orEmpty(),
                response.request.url.toString()
            )
        }
    }

    private fun requiresBody(method: String): Boolean =
        method.equals("POST", ignoreCase = true) ||
            method.equals("PUT", ignoreCase = true) ||
            method.equals("PATCH", ignoreCase = true)

    companion object {
        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"
    }
}
