package com.sleepguard.app.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class Guardian(val id: String, val name: String, val secret: String, val createdAt: Long)
data class Ward(val id: String, val name: String, val secret: String, val createdAt: Long)
data class AppEvent(val time: Long, val type: String, val detail: String)
data class NightSession(
    val date: String,
    val startTs: Long,
    var endTs: Long = 0L,
    var unlockCount: Int = 0,
    var unlockMinutes: Int = 0,
    var interruptions: Int = 0
) {
    val success get() = unlockCount == 0 && interruptions == 0 && endTs > 0
}

object EventType {
    const val LOCK_START = "开始锁定"
    const val LOCK_END = "锁定解除"
    const val UNLOCK = "临时解锁"
    const val UNLOCK_FAIL = "口令错误"
    const val BOOT = "手机开机"
    const val GAP = "监控中断"
    const val TIME_CHANGED = "时间被修改"
    const val SETTINGS = "设置变更"
    const val GUARDIAN_ADD = "新增监护人"
    const val GUARDIAN_DEL = "删除监护人"
    const val ADMIN_OFF = "设备管理员被停用"
    const val ACC_OFF = "无障碍服务停止"
}

class Prefs(context: Context) {

    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("sleep_guard", Context.MODE_PRIVATE)

    companion object {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
        val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
        const val DEFAULT_SELF_MESSAGE =
            "优质的睡眠可以治疗90%的疾病，\n" +
                    "可以提升80%的生活质量，\n" +
                    "可以提高70%的工作效率，\n" +
                    "可以改善60%失败的人际关系。\n" +
                    "你可以掌控你的睡眠，也可以掌控你的人生！"
    }

    // ---------- 基础设置 ----------
    var startMin: Int
        get() = sp.getInt("startMin", 22 * 60)
        set(v) = sp.edit().putInt("startMin", v).apply()

    var endMin: Int
        get() = sp.getInt("endMin", 7 * 60)
        set(v) = sp.edit().putInt("endMin", v).apply()

    /** 周一=bit0 … 周日=bit6，默认全选 */
    var daysMask: Int
        get() = sp.getInt("daysMask", 0b1111111)
        set(v) = sp.edit().putInt("daysMask", v).apply()

    var selfMessage: String
        get() = sp.getString("selfMessage", DEFAULT_SELF_MESSAGE) ?: DEFAULT_SELF_MESSAGE
        set(v) = sp.edit().putString("selfMessage", v).apply()

    var unlockMinutes: Int
        get() = sp.getInt("unlockMinutes", 15)
        set(v) = sp.edit().putInt("unlockMinutes", v).apply()

    var onboardingDone: Boolean
        get() = sp.getBoolean("onboardingDone", false)
        set(v) = sp.edit().putBoolean("onboardingDone", v).apply()

    // ---------- 运行时状态 ----------
    var unlockUntil: Long
        get() = sp.getLong("unlockUntil", 0L)
        set(v) = sp.edit().putLong("unlockUntil", v).apply()

    var expectedLockEndWall: Long
        get() = sp.getLong("expectedLockEndWall", 0L)
        set(v) = sp.edit().putLong("expectedLockEndWall", v).apply()

    var expectedLockEndElapsed: Long
        get() = sp.getLong("expectedLockEndElapsed", 0L)
        set(v) = sp.edit().putLong("expectedLockEndElapsed", v).apply()

    var lastHeartbeat: Long
        get() = sp.getLong("lastHeartbeat", 0L)
        set(v) = sp.edit().putLong("lastHeartbeat", v).apply()

    // ---------- 解锁进度（30分钟有效） ----------
    fun getUnlockProgress(): Pair<Long, MutableSet<String>> {
        val json = sp.getString("unlockProgress", null) ?: return 0L to mutableSetOf()
        return try {
            val o = JSONObject(json)
            val ids = mutableSetOf<String>()
            val arr = o.getJSONArray("ids")
            for (i in 0 until arr.length()) ids.add(arr.getString(i))
            o.getLong("since") to ids
        } catch (e: Exception) {
            0L to mutableSetOf()
        }
    }

    fun saveUnlockProgress(since: Long, ids: Set<String>) {
        val o = JSONObject()
        o.put("since", since)
        o.put("ids", JSONArray(ids.toList()))
        sp.edit().putString("unlockProgress", o.toString()).apply()
    }

    fun clearUnlockProgress() = sp.edit().remove("unlockProgress").apply()

    // ---------- 监护人 ----------
    fun guardians(): List<Guardian> {
        val out = mutableListOf<Guardian>()
        val json = sp.getString("guardians", "[]") ?: "[]"
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(Guardian(o.getString("id"), o.getString("name"), o.getString("secret"), o.getLong("createdAt")))
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun saveGuardians(list: List<Guardian>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("name", it.name).put("secret", it.secret).put("createdAt", it.createdAt))
        }
        sp.edit().putString("guardians", arr.toString()).apply()
    }

    fun addGuardian(name: String, secret: String): Guardian {
        val g = Guardian(UUID.randomUUID().toString(), name, secret, System.currentTimeMillis())
        saveGuardians(guardians() + g)
        return g
    }

    fun removeGuardian(id: String) = saveGuardians(guardians().filter { it.id != id })

    // ---------- 守护对象 ----------
    fun wards(): List<Ward> {
        val out = mutableListOf<Ward>()
        val json = sp.getString("wards", "[]") ?: "[]"
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(Ward(o.getString("id"), o.getString("name"), o.getString("secret"), o.getLong("createdAt")))
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun saveWards(list: List<Ward>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("name", it.name).put("secret", it.secret).put("createdAt", it.createdAt))
        }
        sp.edit().putString("wards", arr.toString()).apply()
    }

    fun addWard(name: String, secret: String): Ward {
        val w = Ward(UUID.randomUUID().toString(), name, secret, System.currentTimeMillis())
        saveWards(wards() + w)
        return w
    }

    fun removeWard(id: String) = saveWards(wards().filter { it.id != id })

    // ---------- 事件日志 ----------
    fun log(e: AppEvent) {
        val json = sp.getString("events", "[]") ?: "[]"
        try {
            val arr = JSONArray(json)
            arr.put(JSONObject().put("time", e.time).put("type", e.type).put("detail", e.detail))
            while (arr.length() > 500) arr.remove(0)
            sp.edit().putString("events", arr.toString()).apply()
        } catch (_: Exception) {
        }
        // 事件同时计入当晚会话
        if (e.type == EventType.UNLOCK) {
            currentNight()?.let {
                it.unlockCount++
                it.unlockMinutes += unlockMinutes
                saveCurrentNight(it)
            }
        } else if (e.type == EventType.GAP) {
            currentNight()?.let {
                it.interruptions++
                saveCurrentNight(it)
            }
        }
    }

    fun events(): List<AppEvent> {
        val out = mutableListOf<AppEvent>()
        val json = sp.getString("events", "[]") ?: "[]"
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(AppEvent(o.getLong("time"), o.getString("type"), o.optString("detail", "")))
            }
        } catch (_: Exception) {
        }
        return out
    }

    // ---------- 每晚会话 ----------
    fun beginNight(startTs: Long) {
        val n = NightSession(dayFmt.format(Date(startTs)), startTs)
        saveCurrentNight(n)
    }

    fun currentNight(): NightSession? {
        val json = sp.getString("currentNight", null) ?: return null
        return try {
            val o = JSONObject(json)
            NightSession(
                o.getString("date"), o.getLong("startTs"), o.getLong("endTs"),
                o.getInt("unlockCount"), o.getInt("unlockMinutes"), o.getInt("interruptions")
            )
        } catch (e: Exception) {
            null
        }
    }

    fun saveCurrentNight(n: NightSession) {
        val o = JSONObject()
        o.put("date", n.date).put("startTs", n.startTs).put("endTs", n.endTs)
        o.put("unlockCount", n.unlockCount).put("unlockMinutes", n.unlockMinutes)
        o.put("interruptions", n.interruptions)
        sp.edit().putString("currentNight", o.toString()).apply()
    }

    fun endNight(endTs: Long) {
        val n = currentNight() ?: return
        n.endTs = endTs
        val nights = nights().toMutableList()
        nights.add(n)
        while (nights.size > 90) nights.removeAt(0)
        val arr = JSONArray()
        nights.forEach {
            arr.put(
                JSONObject().put("date", it.date).put("startTs", it.startTs).put("endTs", it.endTs)
                    .put("unlockCount", it.unlockCount).put("unlockMinutes", it.unlockMinutes)
                    .put("interruptions", it.interruptions)
            )
        }
        sp.edit().putString("nights", arr.toString()).remove("currentNight").apply()
    }

    fun nights(): List<NightSession> {
        val out = mutableListOf<NightSession>()
        val json = sp.getString("nights", "[]") ?: "[]"
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    NightSession(
                        o.getString("date"), o.getLong("startTs"), o.getLong("endTs"),
                        o.getInt("unlockCount"), o.getInt("unlockMinutes"), o.getInt("interruptions")
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    /** 连续成功守护天数（从最近一晚往前数） */
    fun consecutiveDays(): Int {
        val list = nights().sortedByDescending { it.date }
        var count = 0
        var expect: String? = null
        for (n in list) {
            if (!n.success) break
            if (expect == null) {
                expect = n.date
                count++
            } else {
                val prev = dayBefore(expect!!)
                if (n.date == prev) {
                    count++
                    expect = n.date
                } else break
            }
        }
        return count
    }

    private fun dayBefore(day: String): String {
        val d = dayFmt.parse(day) ?: return day
        return dayFmt.format(Date(d.time - 24L * 3600 * 1000))
    }
}
