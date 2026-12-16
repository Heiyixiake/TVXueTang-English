package com.tvxuetang.tv

import android.content.Context
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

/**
 * Public holidays: read from the bundled US federal holiday dataset and cached on the device.
 * Used only to decide whether a holiday follows the Sunday schedule; no family data is sent anywhere.
 */
object HolidayService {
    private fun prefs(context: Context) = context.getSharedPreferences("holidays", Context.MODE_PRIVATE)
    @Volatile private var memo: JSONObject? = null

    fun cached(context: Context): JSONObject {
        memo?.let { return it }
        val data = try { JSONObject(prefs(context).getString("data", "{}") ?: "{}") } catch (_: Exception) { JSONObject() }
        memo = data
        return data
    }

    fun isHoliday(context: Context, cal: Calendar): Boolean = try {
        val dates = cached(context).optJSONObject("dates") ?: return false
        dates.has(dayKey(cal))
    } catch (_: Exception) { false }

    private fun dayKey(cal: Calendar): String = String.format(Locale.US, "%04d-%02d-%02d",
        cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))

    fun info(context: Context): JSONObject {
        val data = cached(context)
        val dates = data.optJSONObject("dates") ?: JSONObject()
        return JSONObject().put("year", data.optInt("year", 0)).put("count", dates.length())
            .put("fetchedAt", data.optLong("fetchedAt", 0)).put("source", data.optString("source", "")).put("dates", dates)
    }

    /** Load the bundled holiday list for one year (no network access is needed). */
    fun fetch(context: Context, year: Int): JSONObject {
        require(year in 2000..2100) { "The year is incorrect" }
        val text = context.assets.open("holidays/$year.json").use { it.readBytes().toString(Charsets.UTF_8) }
        return save(context, year, parse(JSONObject(text)), "Built-in data")
    }

    private fun save(context: Context, year: Int, dates: JSONObject, source: String): JSONObject {
        val data = JSONObject().put("year", year).put("dates", dates)
            .put("source", source).put("fetchedAt", System.currentTimeMillis())
        prefs(context).edit().putString("data", data.toString()).commit()
        memo = null
        return info(context)
    }

    /** Reads the bundled days array (date, name, isOffDay). */
    private fun parse(root: JSONObject): JSONObject {
        val dates = JSONObject()
        val days = root.optJSONArray("days")
        if (days != null) {
            for (i in 0 until days.length()) {
                val item = days.optJSONObject(i) ?: continue
                if (!item.optBoolean("isOffDay", false)) continue
                val date = item.optString("date")
                if (date.isNotEmpty()) dates.put(date, item.optString("name").ifEmpty { "Holiday" })
            }
            return dates
        }
        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val item = root.optJSONObject(key) ?: continue
            if (!item.optBoolean("isOffDay", false)) continue
            val date = item.optString("date").ifEmpty { key }
            if (date.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}"))) dates.put(date, item.optString("name").ifEmpty { "Holiday" })
        }
        return dates
    }
}
