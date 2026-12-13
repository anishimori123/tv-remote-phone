package com.atsu.tvremote

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Finds where a film is streaming in the US, using JustWatch (a free site).
 * "Netflix on TV" uses it to get Netflix's own number for the film, so the TV jumps straight to it.
 * JustWatch is not an official partner, so this can stop working if they change their site.
 */
object Where {
    private const val API = "https://apis.justwatch.com/graphql"
    private const val QUERY = """
query GetSearchTitles(${'$'}searchTitlesFilter: TitleFilter!, ${'$'}country: Country!, ${'$'}language: Language!, ${'$'}first: Int!, ${'$'}filter: OfferFilter!) {
  popularTitles(country: ${'$'}country, filter: ${'$'}searchTitlesFilter, first: ${'$'}first, sortBy: POPULAR, sortRandomSeed: 0) {
    edges { node {
      content(country: ${'$'}country, language: ${'$'}language) { title originalReleaseYear }
      offers(country: ${'$'}country, platform: WEB, filter: ${'$'}filter) {
        monetizationType standardWebURL package { clearName technicalName }
      }
    } }
  }
}"""
    private val KINDS = mapOf("FLATRATE" to "with subscription", "FREE" to "free", "ADS" to "free with ads", "RENT" to "rent", "BUY" to "buy")
    private val http = OkHttpClient()

    data class Offer(val service: String, val kind: String, val url: String) {
        val label get() = "$service ($kind)"
        val included get() = kind == "with subscription" || kind.startsWith("free")
    }

    /** Every place the film can be watched in the US, best first (subscription and free before rent/buy). */
    fun lookup(title: String, year: String?): List<Offer> {
        val filter = JSONObject().put("searchQuery", title).put("objectTypes", JSONArray(listOf("MOVIE"))).put("includeTitlesWithoutUrl", true)
        year?.toIntOrNull()?.let { filter.put("releaseYear", JSONObject().put("min", it).put("max", it)) }
        val body = JSONObject()
            .put("operationName", "GetSearchTitles")
            .put("query", QUERY)
            .put("variables", JSONObject().put("first", 3).put("searchTitlesFilter", filter).put("country", "US")
                .put("language", "en").put("filter", JSONObject().put("bestOnly", false)))
        val text = http.newCall(
            Request.Builder().url(API).post(body.toString().toRequestBody("application/json".toMediaType())).build()
        ).execute().use { it.body?.string() ?: "" }
        val edges = JSONObject(text).optJSONObject("data")?.optJSONObject("popularTitles")?.optJSONArray("edges")
        if (edges == null || edges.length() == 0) return emptyList()
        val offers = edges.getJSONObject(0).getJSONObject("node").optJSONArray("offers") ?: JSONArray()
        val out = mutableListOf<Offer>()
        for (i in 0 until offers.length()) {
            val o = offers.getJSONObject(i)
            val offer = Offer(
                o.optJSONObject("package")?.optString("clearName") ?: "?",
                KINDS[o.optString("monetizationType")] ?: "other",
                o.optString("standardWebURL"),
            )
            if (out.none { it.label == offer.label }) out.add(offer)
        }
        return out.sortedBy { if (it.included) 0 else 1 }
    }

    fun netflixId(url: String): String? = Regex("netflix\\.com/(?:[a-z-]+/)?title/(\\d+)").find(url)?.groupValues?.get(1)
}
