package com.tftcoach.live

import android.content.Context
import org.json.JSONObject

data class MetaCompGuide(
    val name: String,
    val keywords: List<String>,
    val targetLevel: Int,
    val coreItems: String,
    val tip: String
)

class MetaKnowledgeBase(context: Context) {
    private val comps: List<MetaCompGuide> = loadFromAssets(context)
    val setLabel: String = loadSetLabel(context)

    private fun loadSetLabel(context: Context): String {
        return runCatching {
            val raw = context.assets.open("meta_comps.json").bufferedReader().use { it.readText() }
            val json = JSONObject(raw)
            "${json.optString("set", "TFT")} (patch ${json.optString("patch", "")})"
        }.getOrDefault("TFT Set 19 - Nhạc Hội Muôn Màu")
    }

    private fun loadFromAssets(context: Context): List<MetaCompGuide> {
        return runCatching {
            val raw = context.assets.open("meta_comps.json").bufferedReader().use { it.readText() }
            val json = JSONObject(raw)
            val arr = json.getJSONArray("comps")
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val kwArr = obj.getJSONArray("keywords")
                    val kws = List(kwArr.length()) { idx -> kwArr.getString(idx) }
                    add(
                        MetaCompGuide(
                            name = obj.getString("name"),
                            keywords = kws,
                            targetLevel = obj.optInt("targetLevel", 8),
                            coreItems = obj.optString("coreItems", ""),
                            tip = obj.optString("tip", "")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun matchComp(traits: List<TraitState>): MetaCompGuide? {
        if (traits.isEmpty()) return null
        val sorted = traits.sortedByDescending { it.count }
        for (trait in sorted) {
            val normalized = trait.name.lowercase()
            val found = comps.firstOrNull { comp ->
                comp.keywords.any { kw -> normalized.contains(kw.lowercase()) }
            }
            if (found != null) return found
        }
        return null
    }

    fun summaryForPrompt(): String {
        if (comps.isEmpty()) return ""
        return comps.take(10).joinToString(" | ") { c ->
            "${c.name} (cấp ${c.targetLevel}, đồ: ${c.coreItems})"
        }
    }
}
