package com.tvxuetang.tv

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject





object SeedAssets {
    /**
     * 首次启动把内置题库导入本地库。保留题目原始题型（single/boolean/text/multiple），
     * 不能像早期版本那样强制转成单选题——判断题没有 a 选项、填空题用 answers、
     * 多选题用 correctIndices，强转会导致导入事务整批回滚、题库为空。
     */
    fun ensureQuestions(context: Context, store: LocalStore) {
        if (store.countQuestions() > 0) return
        try {
            val raw = context.assets.open("questions.json").use { it.readBytes().toString(Charsets.UTF_8) }
            val arr = JSONArray(raw)
            val normalized = JSONArray()
            for (i in 0 until arr.length()) {
                val src = arr.getJSONObject(i)
                val type = src.optString("type", "single").ifEmpty { "single" }
                val item = JSONObject(src.toString())
                item.put("type", type)
                item.put("q", src.optString("q", src.optString("stem")))
                item.put("difficulty", src.optInt("difficulty", 2))
                item.put("tip", src.optString("tip", ""))
                if (!src.has("subject") || src.optString("subject").isEmpty()) item.put("subject", "General knowledge")
                if (!src.has("level") || src.optString("level").isEmpty()) {
                    item.put("level", src.optString("grade").ifEmpty { "Grade 3" })
                }
                if (!src.has("bank") || src.optString("bank").isEmpty()) item.put("bank", "Built-in bank")
                normalized.put(item)
            }
            // 逐题导入并跳过坏题：单事务批量导入会因一题不合规整批回滚，导致题库为空。
            var ok = 0
            var skipped = 0
            for (i in 0 until normalized.length()) {
                try {
                    store.upsertQuestion(normalized.getJSONObject(i))
                    ok++
                } catch (e: Exception) {
                    skipped++
                    android.util.Log.w("SeedAssets", "Skipped question ${i + 1}: ${e.message}")
                }
            }
            android.util.Log.i("SeedAssets", "Built-in bank import finished: ok=$ok skipped=$skipped")
        } catch (e: Exception) {
            android.util.Log.e("SeedAssets", "Built-in bank import failed", e)
        }
    }
}
