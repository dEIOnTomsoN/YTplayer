package com.privatestream.app.data.importer

import android.content.Context
import android.net.Uri
import com.privatestream.app.data.local.dao.SubscriptionDao
import com.privatestream.app.data.local.entity.SubscribedChannelEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

data class ImportSummary(
    /** Valid channels found in the file (after de-duplication). */
    val found: Int,
    /** Newly inserted rows. */
    val imported: Int,
    /** Valid channels that were already subscribed. */
    val alreadySubscribed: Int,
    /** Rows that had no usable channel id / URL. */
    val invalidRows: Int
)

class SubscriptionImportException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

/**
 * Offline import of subscriptions. Accepts:
 *  - Google Takeout CSV  (subscriptions.csv: "Channel ID,Channel URL,Channel title")
 *  - Google Takeout JSON (subscriptions.json: array of youtube#subscription objects)
 *  - NewPipe export JSON ({"subscriptions":[{"service_id":0,"url":...,"name":...}]})
 *
 * Takeout carries no avatars; they can be back-filled later via [SubscriptionDao.updateAvatar]
 * once the channel is fetched through the extractor.
 */
@Singleton
class SubscriptionImporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: SubscriptionDao
) {

    /** @throws SubscriptionImportException with a user-presentable message. */
    suspend fun importFromUri(uri: Uri): ImportSummary = withContext(Dispatchers.IO) {
        val text = try {
            context.contentResolver.openInputStream(uri)
                ?.use { it.bufferedReader(Charsets.UTF_8).readText() }
                ?: throw SubscriptionImportException("Could not open the selected file.")
        } catch (e: IOException) {
            throw SubscriptionImportException("Could not read the selected file.", e)
        }
        importFromText(text)
    }

    suspend fun importFromText(raw: String): ImportSummary = withContext(Dispatchers.IO) {
        val outcome = parse(raw)
        if (outcome.channels.isEmpty()) {
            throw SubscriptionImportException("No subscriptions were found in this file.")
        }
        val rowIds = dao.insertAllIgnoringExisting(outcome.channels)
        val inserted = rowIds.count { it != -1L }
        ImportSummary(
            found = outcome.channels.size,
            imported = inserted,
            alreadySubscribed = outcome.channels.size - inserted,
            invalidRows = outcome.invalidRows
        )
    }

    // ------------------------------------------------------------------
    // Parsing (pure functions; no Android I/O beyond org.json)
    // ------------------------------------------------------------------

    internal data class ParseOutcome(
        val channels: List<SubscribedChannelEntity>,
        val invalidRows: Int
    )

    internal fun parse(raw: String, now: Long = System.currentTimeMillis()): ParseOutcome {
        val text = raw.removePrefix("\uFEFF").trim()
        if (text.isEmpty()) throw SubscriptionImportException("The file is empty.")
        return try {
            if (text.startsWith("[") || text.startsWith("{")) parseJson(text, now)
            else parseCsv(text, now)
        } catch (e: JSONException) {
            throw SubscriptionImportException("The JSON file is malformed.", e)
        }
    }

    private fun parseJson(text: String, now: Long): ParseOutcome {
        val items: JSONArray = if (text.startsWith("[")) {
            JSONArray(text)
        } else {
            JSONObject(text).optJSONArray("subscriptions")
                ?: throw SubscriptionImportException("Unrecognised JSON format.")
        }

        val channels = LinkedHashMap<String, SubscribedChannelEntity>()
        var invalid = 0

        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i)
            if (item == null) {
                invalid++
                continue
            }

            val entity: SubscribedChannelEntity? = if (item.has("snippet")) {
                // Google Takeout / YouTube Data API shape
                val snippet = item.optJSONObject("snippet")
                val channelId = snippet?.optJSONObject("resourceId")?.str("channelId")
                val url = normalizeChannelUrl(null, channelId)
                val title = snippet?.str("title") ?: channelId
                val avatar = snippet?.optJSONObject("thumbnails")
                    ?.optJSONObject("default")?.str("url")
                val subscribedAt = snippet?.str("publishedAt")?.let { parseIso(it) } ?: now
                if (url != null && title != null) {
                    SubscribedChannelEntity(url, title, avatar, subscribedAt)
                } else null
            } else {
                // NewPipe export shape (service_id 0 == YouTube)
                val isYoutube = !item.has("service_id") || item.optInt("service_id", 0) == 0
                val url = if (isYoutube) normalizeChannelUrl(item.str("url"), null) else null
                val name = item.str("name") ?: url
                if (url != null && name != null) {
                    SubscribedChannelEntity(url, name, null, now)
                } else null
            }

            if (entity == null) invalid++ else channels.putIfAbsent(entity.channelUrl, entity)
        }
        return ParseOutcome(channels.values.toList(), invalid)
    }

    private fun parseCsv(text: String, now: Long): ParseOutcome {
        val rows = parseCsvRows(text)
        if (rows.size < 2) throw SubscriptionImportException("The CSV file has no data rows.")

        val header = rows.first().map { it.trim().lowercase() }
        val urlCol = header.indexOfFirst { it.contains("url") }
        val idCol = header.indexOfFirst { it == "channel id" || it == "channel_id" || it == "id" }
        val titleCol = header.indexOfFirst { it.contains("title") || it.contains("name") }
        if (urlCol < 0 && idCol < 0) {
            throw SubscriptionImportException(
                "Unrecognised CSV header. Expected Takeout columns: Channel ID, Channel URL, Channel title."
            )
        }

        val channels = LinkedHashMap<String, SubscribedChannelEntity>()
        var invalid = 0

        for (row in rows.drop(1)) {
            val url = normalizeChannelUrl(row.getOrNull(urlCol)?.nullIfBlank(), row.getOrNull(idCol)?.nullIfBlank())
            if (url == null) {
                invalid++
                continue
            }
            val title = row.getOrNull(titleCol)?.nullIfBlank() ?: url
            channels.putIfAbsent(url, SubscribedChannelEntity(url, title, null, now))
        }
        return ParseOutcome(channels.values.toList(), invalid)
    }

    /** Minimal RFC-4180 parser: quoted fields, escaped quotes (""), embedded newlines. */
    private fun parseCsvRows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0

        fun endField() {
            row.add(field.toString())
            field.setLength(0)
        }

        fun endRow() {
            endField()
            if (row.any { it.isNotBlank() }) rows.add(row)
            row = mutableListOf()
        }

        while (i < text.length) {
            val c = text[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(c)
                }
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    ',' -> endField()
                    '\r' -> {
                        if (i + 1 < text.length && text[i + 1] == '\n') i++
                        endRow()
                    }
                    '\n' -> endRow()
                    else -> field.append(c)
                }
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }

    /** Canonicalises to what NewPipeExtractor uses: https://www.youtube.com/channel/UC... */
    internal fun normalizeChannelUrl(url: String?, channelId: String?): String? {
        val trimmedUrl = url?.trim().orEmpty()
        if (trimmedUrl.isNotEmpty()) {
            return trimmedUrl
                .replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://")
                .replaceFirst("://youtube.com", "://www.youtube.com")
                .replaceFirst("://m.youtube.com", "://www.youtube.com")
                .trimEnd('/')
        }
        val id = channelId?.trim().orEmpty()
        return if (id.isNotEmpty()) "https://www.youtube.com/channel/$id" else null
    }

    private fun parseIso(value: String): Long? =
        runCatching { Instant.parse(value).toEpochMilli() }.getOrNull()

    private fun String.nullIfBlank(): String? = takeIf { it.isNotBlank() }

    /** org.json returns the literal string "null" for JSON nulls; this avoids that trap. */
    private fun JSONObject.str(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
}
