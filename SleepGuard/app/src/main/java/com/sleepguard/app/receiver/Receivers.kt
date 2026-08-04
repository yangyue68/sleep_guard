package com.sleepguard.app.receiver

import android.app.admin.DeviceAdminReceiver
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.sleepguard.app.data.AppEvent
import com.sleepguard.app.data.EventType
import com.sleepguard.app.data.Prefs
import com.sleepguard.app.service.GuardService

/** 开机自启 / 应用更新 / 时间变更 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val p = Prefs(context)
        val now = System.currentTimeMillis()
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> {
                p.log(AppEvent(now, EventType.BOOT, ""))
                // 开机后开机计时清零，elapsed 防改时间锚点失效，清除（墙面时间锚点仍保留）
                p.expectedLockEndElapsed = 0L
                if (p.onboardingDone) GuardService.start(context)
            }
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                if (p.onboardingDone) GuardService.start(context)
            }
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> {
                p.log(AppEvent(now, EventType.TIME_CHANGED, ""))
                if (p.onboardingDone) GuardService.start(context)
            }
        }
    }
}

/** 设备管理员：防卸载 + 锁屏能力 */
class AdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        Prefs(context).log(AppEvent(System.currentTimeMillis(), EventType.SETTINGS, "设备管理员已激活"))
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        return "⚠️ 停用设备管理员后，本应用将可被卸载。若现在是锁定时段，请坚持到早晨再操作。"
    }

    override fun onDisabled(context: Context, intent: Intent) {
        Prefs(context).log(AppEvent(System.currentTimeMillis(), EventType.ADMIN_OFF, ""))
    }
}