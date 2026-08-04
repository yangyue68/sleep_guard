package com.sleepguard.app.util

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.sleepguard.app.data.Prefs
import java.util.Calendar

/** 锁定策略核心：时段判断、白名单、防改时间 */
object LockEngine {

    const val PKG = "com.sleepguard.app"

    /** 永远放行的系统组件与锁定页固定出口（电话、短信、相机、桌面、系统UI、本应用） */
    val ALWAYS_ALLOWED = setOf(
        PKG,
        "android",
        "com.android.systemui",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.packageinstaller",
        "com.android.intentresolver",
        "com.google.android.intentresolver",
        "com.coloros.resolver",
        "com.oplus.resolver",
        "com.heytap.resolver",
        "com.coloros.safecenter",
        "com.oplus.safecenter",
        "com.heytap.safecenter",
        "com.coloros.securitypermission",
        "com.oplus.securitypermission",
        "com.heytap.securitypermission",
        "com.oplus.permissioncontroller",
        "com.android.incallui",
        "com.android.dialer",
        "com.android.contacts",
        "com.android.server.telecom",
        "com.android.phone",
        "com.miui.dialer",
        "com.android.mms",
        "com.google.android.apps.messaging",
        "com.miui.mms",
        "com.coloros.mms",
        "com.oplus.mms",
        "com.heytap.mms",
        "com.nearme.mms",
        "com.samsung.android.messaging",
        "com.android.camera",
        "com.miui.camera",
        "com.google.android.GoogleCamera",
        "org.codeaurora.snapcam",
        "com.sec.android.app.camera",
        "com.huawei.camera",
        "com.oplus.camera",
        "com.coloros.camera",
        "com.heytap.camera",
        "com.oppo.camera",
        "com.vivo.camera",
        "com.miui.home",
        "com.android.launcher",
        "com.android.launcher3",
        "com.google.android.apps.nexuslauncher"
    )

    private fun minutesOfDay(cal: Calendar): Int =
        cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)

    /** 当前是否处于设定的锁定时段（跨天时段，凌晨归属于"昨晚"） */
    fun inScheduleWindow(p: Prefs, now: Long = System.currentTimeMillis()): Boolean {
        val start = p.startMin
        val end = p.endMin
        if (start == end) return false
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        val m = minutesOfDay(cal)
        // 跨天时，凌晨时段属于前一天的"晚上"
        val dayToCheck = if (start > end && m < end) {
            (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
        } else cal
        val dow = dayToCheck.get(Calendar.DAY_OF_WEEK) // 1=周日..7=周六
        val bit = 1 shl ((dow + 5) % 7) // 周一=bit0 … 周日=bit6
        if (p.daysMask and bit == 0) return false
        return if (start > end) (m >= start || m < end) else (m in start until end)
    }

    /** 假定当前在窗口内，返回窗口结束时间戳 */
    fun windowEndMillis(p: Prefs, now: Long): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        val endCal = (cal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, p.endMin / 60)
            set(Calendar.MINUTE, p.endMin % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (endCal.timeInMillis <= now) endCal.add(Calendar.DAY_OF_YEAR, 1)
        return endCal.timeInMillis
    }

    /** 综合判定：此刻是否应处于锁定（含临时解锁豁免与防改时间保持） */
    fun isLockActive(p: Prefs): Boolean {
        val now = System.currentTimeMillis()
        if (now < p.unlockUntil) return false // 临时解锁中
        if (inScheduleWindow(p, now)) return true
        // 防改时间：时钟被拨快导致"看似过了窗口"，用开机计时继续锁定
        val ee = p.expectedLockEndElapsed
        if (ee > 0 && SystemClock.elapsedRealtime() < ee) return true
        // 时钟被拨慢导致"看似没到窗口结束"，用记录的墙面时间继续锁定
        if (p.expectedLockEndWall > 0 && now < p.expectedLockEndWall) return true
        return false
    }

    /** 距离锁定期满还剩毫秒（用于倒计时显示），0表示不在锁定 */
    fun lockRemainMillis(p: Prefs): Long {
        if (!isLockActive(p)) return 0L
        val now = System.currentTimeMillis()
        val ends = mutableListOf<Long>()
        if (inScheduleWindow(p, now)) ends.add(windowEndMillis(p, now))
        if (p.expectedLockEndWall > 0) ends.add(p.expectedLockEndWall)
        if (p.expectedLockEndElapsed > 0) {
            ends.add(now + (p.expectedLockEndElapsed - SystemClock.elapsedRealtime()))
        }
        val end = ends.maxOrNull() ?: return 0L
        return (end - now).coerceAtLeast(0L)
    }

    /** 判断该包名此刻是否应被拦截 */
    fun shouldBlock(context: Context, p: Prefs, pkg: String?): Boolean {
        if (pkg.isNullOrEmpty()) return false
        if (pkg == PKG) return false
        if (ALWAYS_ALLOWED.contains(pkg)) return false
        if (!isLockActive(p)) return false
        if (isInputMethodPackage(context, pkg)) return false
        return true
    }

    fun isInputMethodPackage(context: Context, pkg: String): Boolean = inputMethodPackages(context).contains(pkg)

    /** 输入法放行，否则锁定页里的紧急解锁口令无法输入。 */
    private fun inputMethodPackages(context: Context): Set<String> {
        val out = mutableSetOf<String>()
        fun addFromSetting(value: String?) {
            value.orEmpty().split(':').forEach { entry ->
                val component = entry.substringBefore(';')
                val pkg = component.substringBefore('/')
                if (pkg.isNotBlank()) out.add(pkg)
            }
        }
        try {
            addFromSetting(Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD))
            addFromSetting(Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_INPUT_METHODS))
        } catch (_: Exception) {
        }
        return out
    }

    fun formatMin(min: Int): String = String.format("%02d:%02d", min / 60, min % 60)

    /** 距离下次锁定开始还剩毫秒（不在锁定时调用） */
    fun millisUntilNextLock(p: Prefs, now: Long = System.currentTimeMillis()): Long {
        // 简单采样：未来48小时内第一个进入窗口的时刻
        var t = now / 60000 * 60000 + 60000
        val limit = now + 48L * 3600 * 1000
        while (t < limit) {
            if (inScheduleWindow(p, t)) return t - now
            t += 60000
        }
        return -1L
    }
}
