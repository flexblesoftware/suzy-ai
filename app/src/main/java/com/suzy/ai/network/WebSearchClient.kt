package com.suzy.ai.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

data class WebSearchResultItem(
    val title: String,
    val snippet: String,
    val url: String,
    val source: String,
    val publishedDate: String = ""
)

data class WebSearchResponse(
    val query: String,
    val provider: String,
    val results: List<WebSearchResultItem>,
    val fromCache: Boolean = false,
    val cachedAtMs: Long = System.currentTimeMillis()
)

object WebSearchClient {

    private const val CACHE_TTL_MS = 10 * 60 * 1000L // 10 minutes
    private val cache = ConcurrentHashMap<String, WebSearchResponse>()

    val supportedProviders = listOf(
        "duckduckgo" to "DuckDuckGo (Free, No Key)",
        "tavily" to "Tavily Search API (BYOK)",
        "serper" to "Serper.dev Google API (BYOK)"
    )

    fun clearCache() {
        cache.clear()
    }

    suspend fun testConnection(provider: String, apiKey: String): Result<String> {
        val res = search("Android latest version", provider, apiKey, bypassCache = true)
        return res.fold(
            onSuccess = { r -> Result.success("OK: ${r.provider.uppercase()} returned ${r.results.size} results") },
            onFailure = { e -> Result.failure(e) }
        )
    }

    suspend fun search(
        query: String,
        provider: String = "duckduckgo",
        apiKey: String = "",
        bypassCache: Boolean = false
    ): Result<WebSearchResponse> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Search query cannot be empty"))
        }

        val normProvider = provider.lowercase().trim().ifBlank { "duckduckgo" }
        val cacheKey = "$normProvider::$cleanQuery"
        if (!bypassCache) {
            val cached = cache[cacheKey]
            if (cached != null && (System.currentTimeMillis() - cached.cachedAtMs) < CACHE_TTL_MS) {
                return@withContext Result.success(cached.copy(fromCache = true))
            }
        }

        val outcome = when (normProvider) {
            "tavily" -> searchTavily(cleanQuery, apiKey.trim())
            "serper" -> searchSerper(cleanQuery, apiKey.trim())
            else -> searchDuckDuckGo(cleanQuery)
        }

        outcome.onSuccess { resp ->
            cache[cacheKey] = resp
        }
        outcome
    }

    private fun searchDuckDuckGo(query: String): Result<WebSearchResponse> {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = URL("https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10000
                readTimeout = 12000
                setRequestProperty("User-Agent", "SuzyAI-Android/8.0")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            conn.disconnect()
            if (code !in 200..299) {
                return Result.failure(IllegalStateException("DuckDuckGo HTTP $code"))
            }

            val root = JSONObject(body)
            val items = mutableListOf<WebSearchResultItem>()

            val abstractText = root.optString("AbstractText").trim()
            val abstractUrl = root.optString("AbstractURL").trim()
            val heading = root.optString("Heading").trim().ifBlank { query }
            val source = root.optString("AbstractSource").trim().ifBlank { "DuckDuckGo" }
            if (abstractText.isNotBlank() && isValidHttpUrl(abstractUrl)) {
                items.add(WebSearchResultItem(heading, abstractText.take(360), abstractUrl, source))
            }

            val related = root.optJSONArray("RelatedTopics") ?: JSONArray()
            for (i in 0 until related.length()) {
                if (items.size >= 8) break
                val obj = related.optJSONObject(i) ?: continue
                val text = obj.optString("Text").trim()
                val firstUrl = obj.optString("FirstURL").trim()
                if (text.isNotBlank() && isValidHttpUrl(firstUrl)) {
                    val title = text.substringBefore(" - ").take(90)
                    items.add(WebSearchResultItem(title, text.take(280), firstUrl, "DuckDuckGo"))
                } else {
                    val subTopics = obj.optJSONArray("Topics") ?: continue
                    for (j in 0 until subTopics.length()) {
                        if (items.size >= 8) break
                        val sub = subTopics.optJSONObject(j) ?: continue
                        val st = sub.optString("Text").trim()
                        val su = sub.optString("FirstURL").trim()
                        if (st.isNotBlank() && isValidHttpUrl(su)) {
                            items.add(WebSearchResultItem(st.substringBefore(" - ").take(90), st.take(280), su, "DuckDuckGo"))
                        }
                    }
                }
            }

            Result.success(WebSearchResponse(query, "duckduckgo", items))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun searchTavily(query: String, apiKey: String): Result<WebSearchResponse> {
        if (apiKey.isBlank()) {
            return Result.failure(IllegalStateException("Tavily API key is missing. Configure it in Settings > Web Search Studio."))
        }
        return try {
            val payload = JSONObject().apply {
                put("api_key", apiKey)
                put("query", query)
                put("search_depth", "basic")
                put("max_results", 6)
            }
            val conn = (URL("https://api.tavily.com/search").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12000
                readTimeout = 15000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                it.write(payload.toString())
                it.flush()
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            conn.disconnect()
            if (code !in 200..299) {
                return Result.failure(IllegalStateException("Tavily HTTP $code: ${body.take(160)}"))
            }
            val root = JSONObject(body)
            val arr = root.optJSONArray("results") ?: JSONArray()
            val items = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val u = o.optString("url").trim()
                    if (!isValidHttpUrl(u)) continue
                    add(
                        WebSearchResultItem(
                            title = o.optString("title").ifBlank { u },
                            snippet = o.optString("content").take(320),
                            url = u,
                            source = "Tavily",
                            publishedDate = o.optString("published_date")
                        )
                    )
                }
            }
            Result.success(WebSearchResponse(query, "tavily", items))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun searchSerper(query: String, apiKey: String): Result<WebSearchResponse> {
        if (apiKey.isBlank()) {
            return Result.failure(IllegalStateException("Serper.dev API key is missing. Configure it in Settings > Web Search Studio."))
        }
        return try {
            val payload = JSONObject().apply {
                put("q", query)
                put("num", 6)
            }
            val conn = (URL("https://google.serper.dev/search").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12000
                readTimeout = 15000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("X-API-KEY", apiKey)
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                it.write(payload.toString())
                it.flush()
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            conn.disconnect()
            if (code !in 200..299) {
                return Result.failure(IllegalStateException("Serper HTTP $code: ${body.take(160)}"))
            }
            val root = JSONObject(body)
            val arr = root.optJSONArray("organic") ?: JSONArray()
            val items = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val u = o.optString("link").trim()
                    if (!isValidHttpUrl(u)) continue
                    add(
                        WebSearchResultItem(
                            title = o.optString("title").ifBlank { u },
                            snippet = o.optString("snippet").take(320),
                            url = u,
                            source = "Serper",
                            publishedDate = o.optString("date")
                        )
                    )
                }
            }
            Result.success(WebSearchResponse(query, "serper", items))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun isValidHttpUrl(url: String): Boolean {
        return url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)
    }
}
