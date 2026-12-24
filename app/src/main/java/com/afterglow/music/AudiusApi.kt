package com.afterglow.music

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL

/** Read-only Audius API client. Search and streaming URLs are provided by Audius. */
object AudiusApi {
    private const val BASE_URL = "https://api.audius.co/v1"
    private const val APP_NAME = "AFTERGLOW"

    data class RemoteTrack(
        val id: String,
        val title: String,
        val artist: String,
        val artworkUrl: String?,
        val durationSeconds: Int
    )

    suspend fun searchTracks(query: String, limit: Int = 20): List<RemoteTrack> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val encoded = URLEncoder.encode(query, "UTF-8")
        val json = getJson("$BASE_URL/tracks/search?query=$encoded&limit=$limit&app_name=$APP_NAME")
        val data = json.optJSONArray("data") ?: return@withContext emptyList()
        buildList {
            for (i in 0 until data.length()) {
                val item = data.optJSONObject(i) ?: continue
                val user = item.optJSONObject("user")
                val artwork = item.optJSONObject("artwork")
                add(
                    RemoteTrack(
                        id = item.optString("id"),
                        title = item.optString("title", "Unknown title"),
                        artist = user?.optString("name", "Unknown artist") ?: "Unknown artist",
                        artworkUrl = artwork?.optString("150x150")?.takeIf { it.isNotBlank() },
                        durationSeconds = item.optInt("duration", 0)
                    )
                )
            }
        }
    }

    /** Returns the official Audius stream endpoint for a track. */
    fun streamUrl(trackId: String): String =
        "$BASE_URL/tracks/${URLEncoder.encode(trackId, "UTF-8")}/stream?app_name=$APP_NAME"

    private fun getJson(address: String): JSONObject {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 15000
        connection.readTimeout = 20000
        connection.setRequestProperty("Accept", "application/json")
        return try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream.bufferedReader().use { it.readText() }
            if (code !in 200..299) error("Audius API returned HTTP $code")
            JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }
}
