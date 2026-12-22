package com.jarvispocket.weather

import android.content.Context
import android.net.Uri
import com.jarvispocket.AppPreferences
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class WeatherRepository(context: Context) {
    private val prefs = context.getSharedPreferences("weather-cache", Context.MODE_PRIVATE)
    private val appPreferences = AppPreferences(context)
    fun cached(): String? = prefs.getString("summary", null)
    fun cacheAgeMillis(): Long? = prefs.getLong("updated", 0L).takeIf { it > 0L }
        ?.let { (System.currentTimeMillis() - it).coerceAtLeast(0L) }

    fun fetch(latitude: Double, longitude: Double): String {
        check(!appPreferences.offline) { "Weather is unavailable while offline mode is enabled." }
        val connection = URL("https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude&current=temperature_2m,weather_code")
            .openConnection() as HttpURLConnection
        connection.connectTimeout = 5_000
        connection.readTimeout = 5_000
        return try {
            connection.inputStream.bufferedReader().use { it.readText() }.let { body ->
                val current = JSONObject(body).getJSONObject("current")
                val summary = "${current.getDouble("temperature_2m")}°C, weather code ${current.getInt("weather_code")}"
                prefs.edit().putString("summary", summary).putLong("updated", System.currentTimeMillis()).apply()
                summary
            }
        } finally {
            connection.disconnect()
        }
    }

    fun fetchForCity(city: String): String {
        require(city.isNotBlank()) { "Choose a city in Settings to get weather." }
        check(!appPreferences.offline) { "Weather is unavailable while offline mode is enabled." }
        val query = Uri.encode(city)
        val geocoding = URL("https://geocoding-api.open-meteo.com/v1/search?name=$query&count=1&language=en&format=json")
            .openConnection() as HttpURLConnection
        geocoding.connectTimeout = 5_000
        geocoding.readTimeout = 5_000
        val coordinates = try {
            geocoding.inputStream.bufferedReader().use { JSONObject(it.readText()) }
                .optJSONArray("results")?.optJSONObject(0)
                ?: error("I couldn't find that city.")
        } finally {
            geocoding.disconnect()
        }
        return fetch(coordinates.getDouble("latitude"), coordinates.getDouble("longitude"))
    }

    fun cachedSummary(): String? {
        val summary = cached() ?: return null
        val age = cacheAgeMillis() ?: return summary
        val ageHours = age / 3_600_000L
        return if (ageHours >= 12) "$summary (updated $ageHours hours ago)" else summary
    }
}
