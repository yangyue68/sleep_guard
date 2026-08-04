package com.sleepguard.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.sleepguard.app.R
import com.sleepguard.app.data.AppEvent
import com.sleepguard.app.data.EventType
import com.sleepguard.app.data.Prefs
import com.sleepguard.app.receiver.AdminReceiver
import com.sleepguard.app.ui.MainActivity
import com.sleepguard.app.util.LockEngine

/** 前台守护服务：心跳、锁定开始/结束事件、自动息屏、防改时间、健康巡检 */
class GuardService : Service() {

    companion object {
        const val CHANNEL_ID = "guard"
        const val NOTI_ID = 1
        var running = false
            private set

        fun start(ctx: Context) {
            val i = Intent(ctx, GuardService::class.java)
            ContextCompat.startForegroundService(ctx, i)
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var wasInWindow = false
    private var a11yDeadSince = 0L

    private val tick = object : Runnable {
        override fun run() {
            try {
                doTick()
            } catch (_: Throwable) {
            }
            handler.postDelayed(this, 60_000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        running = true
        createChannel()
        val noti = buildNotification(false)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTI_ID, noti, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTI_ID, noti)
        }
        detectGap()
        handler.post(tick)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        running = false
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // ---------------- 每分钟心跳 ----------------

    private fun doTick() {
        val p = Prefs(this)
        val now = System.currentTimeMillis()
        val inWin = LockEngine.inScheduleWindow(p, now)

        if (inWin) {
            // 记录预期结束（双时间源，防改时间）
            val end = LockEngine.windowEndMillis(p, now)
            p.expectedLockEndWall = end
            p.expectedLockEndElapsed = SystemClock.elapsedRealtime() + (end - now)
            p.lastHeartbeat = now
        }

        // 锁定开始/结束事件（以计划窗口为准；临时解锁不算结束）
        val elapsed = SystemClock.elapsedRealtime()
        val windowTrulyEnded = !inWin && (p.expectedLockEndElapsed <= 0L || elapsed >= p.expectedLockEndElapsed)
                && (p.expectedLockEndWall <= 0L || now >= p.expectedLockEndWall)

        if (inWin && !wasInWindow) {
            wasInWindow = true
            // 服务重启时若当晚会话已存在，不重复记录开始事件
            if (p.currentNight() == null) {
                p.log(AppEvent(now, EventType.LOCK_START, ""))
                p.beginNight(now)
                lockScreenNow()
            }
        } else if (windowTrulyEnded && wasInWindow) {
            wasInWindow = false
            p.log(AppEvent(now, EventType.LOCK_END, ""))
            p.endNight(now)
            p.expectedLockEndWall = 0L
            p.expectedLockEndElapsed = 0L
        }

        // 定时巡检：锁定期内每分钟主动检查前台（防止事件漏发）
        if (LockEngine.isLockActive(p)) {
            LockAccessibilityService.instance?.enforceNow()
        }

        // 健康巡检：锁定期内无障碍异常超过2分钟 → 告警
        healthCheck(p, now)

        updateNotification(LockEngine.isLockActive(p))
    }

    private fun healthCheck(p: Prefs, now: Long) {
        val lockActive = LockEngine.isLockActive(p)
        val a11yAlive = LockAccessibilityService.instance != null
        if (lockActive && !a11yAlive) {
            if (a11yDeadSince == 0L) a11yDeadSince = now
            if (now - a11yDeadSince > 2 * 60000L) {
                p.log(AppEvent(now, EventType.GAP, "无障碍服务异常，拦截可能失效"))
                a11yDeadSince = 0L
                notifyAlarm()
            }
        } else {
            a11yDeadSince = 0L
        }
    }

    /** 到点自动息屏（需设备管理员） */
    private fun lockScreenNow() {
        try {
            val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            val cn = ComponentName(this, AdminReceiver::class.java)
            if (dpm.isAdminActive(cn)) dpm.lockNow()
        } catch (_: Throwable) {
        }
    }

    /** 服务重启时检测上次心跳以来的监控空窗 */
    private fun detectGap() {
        val p = Prefs(this)
        val last = p.lastHeartbeat
        val now = System.currentTimeMillis()
        if (last <= 0L) return
        val gap = now - last
        if (gap < 4 * 60000L) return
        // 空窗是否与某个锁定窗口有交叠（5分钟采样）
        var t = last
        var overlapped = false
        while (t < now) {
            if (LockEngine.inScheduleWindow(p, t)) {
                overlapped = true
                break
            }
            t += 5 * 60000L
        }
        if (overlapped) {
            val mins = gap / 60000
            p.log(AppEvent(last, EventType.GAP, "监控中断约${mins}分钟（可能重启/进安全模式/被清理）"))
        }
    }

    // ---------------- 通知 ----------------

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.noti_channel_name), NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel("alarm", "异常告警", NotificationManager.IMPORTANCE_HIGH)
        )
    }

    private fun buildNotification(locking: Boolean): Notification {
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val text = if (locking) getString(R.string.noti_text_locking) else getString(R.string.noti_text_running)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(pi)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    private fun updateNotification(locking: Boolean) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTI_ID, buildNotification(locking))
    }

    private fun notifyAlarm() {
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(this, "alarm")
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("⚠️ 睡眠守护异常")
            .setContentText("无障碍服务已停止，拦截失效！点击修复")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(2, n)
    }
}