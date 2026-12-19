package tw.deskpet

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

/** 把設定與資料匯出成 JSON，或從 JSON 還原 */
object Backup {
    private val FILES = listOf(PetConfig.PREFS, "data")

    fun export(ctx: Context): String {
        val root = JSONObject().put("app", "deskpet").put("version", 1)
        for (name in FILES) {
            val o = JSONObject()
            ctx.getSharedPreferences(name, Context.MODE_PRIVATE).all.forEach { (k, v) ->
                val t = when (v) { is Boolean -> "b"; is Int -> "i"; is Long -> "l"; is Float -> "f"; is String -> "s"; else -> return@forEach }
                o.put(k, JSONObject().put("t", t).put("v", v))
            }
            root.put(name, o)
        }
        return root.toString(2)
    }

    /** 成功回傳 true；格式不對就什麼都不改 */
    fun import(ctx: Context, json: String): Boolean = runCatching {
        val root = JSONObject(json)
        require(root.optString("app") == "deskpet")
        for (name in FILES) {
            val o = root.optJSONObject(name) ?: continue
            val e: SharedPreferences.Editor = ctx.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear()
            o.keys().forEach { k ->
                val item = o.getJSONObject(k)
                when (item.getString("t")) {
                    "b" -> e.putBoolean(k, item.getBoolean("v"))
                    "i" -> e.putInt(k, item.getInt("v"))
                    "l" -> e.putLong(k, item.getLong("v"))
                    "f" -> e.putFloat(k, item.getDouble("v").toFloat())
                    "s" -> e.putString(k, item.getString("v"))
                }
            }
            e.commit()
        }
        PetData.reload(ctx)
        true
    }.getOrDefault(false)

    fun clearData(ctx: Context) {
        ctx.getSharedPreferences("data", Context.MODE_PRIVATE).edit().clear().commit()
        PetData.reminders.toList().forEach { Reminders.cancel(ctx, it) }
        PetData.reload(ctx)
    }
}
