package com.sleepguard.app.service

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import com.sleepguard.app.data.AppEvent
import com.sleepguard.app.data.EventType
import com.sleepguard.app.data.Prefs
import com.sleepguard.app.util.LockEngine

/** 核心拦截服务：监听前台App切换，锁定时段内弹回非白名单应用 */
class LockAccessibilityService : AccessibilityService() {

    companion object {
        var instance: LockAccessibilityService? = null
            private set

        /** 电话相关白名单：来电/拨号界面到前台时收起锁定页 */
        val PHONE_RELATED = setOf(
            "com.android.incallui",
            "com.android.dialer",
            "com.android.contacts",
            "com.android.server.telecom",
            "com.android.phone",
            "com.miui.dialer"
        )
    }

    private lateinit var overlay: OverlayController
    private lateinit var p: Prefs
    private var lastBlockAt = 0L
    private val temporaryAllowed = mutableMapOf<String, Long>()
    private var allowNextForegroundUntil = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        p = Prefs(this)
        overlay = OverlayController(this)
        GuardService.start(this)
        // 刚连接时若正处于锁定，立即检查当前前台
        enforceNow()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return // 自己的界面不处理

        // 解锁验证中途切到别的App：收走解锁页（进度保留）。输入法窗口除外，否则无法输入口令。
        if (overlay.isUnlockShowing && pkg != packageName && !LockEngine.isInputMethodPackage(this, pkg)) {
            overlay.cancelUnlock()
        }

        if (LockEngine.shouldBlock(this, p, pkg) && !isTemporarilyAllowed(pkg) && !consumeExitAllowance(pkg)) {
            // 节流，避免重复弹跳
            val now = System.currentTimeMillis()
            if (now - lastBlockAt < 800) return
            lastBlockAt = now
            performGlobalAction(GLOBAL_ACTION_HOME)
            overlay.showLock()
        } else {
            // 电话类白名单（来电/拨号/通讯录）到前台：收起锁定页让出操作空间；
            // 桌面等其他白名单不冲掉锁定页，保持"强制锁屏"观感。
            if (overlay.isLockShowing && PHONE_RELATED.contains(pkg)) {
                overlay.hideLock()
            } else if (!LockEngine.isLockActive(p) &&
                (overlay.isLockShowing || overlay.isUnlockShowing ||
                        overlay.isMindfulnessShowing || overlay.isGuardCodesShowing)
            ) {
                overlay.hideWhenUnlocked()
            }
        }
    }

    /** 主动检查当前前台应用并拦截（服务重连/定时巡检时调用） */
    fun enforceNow() {
        if (!LockEngine.isLockActive(p)) {
            overlay.hideWhenUnlocked()
            return
        }
        val pkg = rootInActiveWindow?.packageName?.toString() ?: return
        if (LockEngine.shouldBlock(this, p, pkg) && !isTemporarilyAllowed(pkg) && !consumeExitAllowance(pkg)) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            overlay.showLock()
        }
    }

    fun previewLock() = overlay.showLock(preview = true)

    fun allowTemporarily(pkg: String, minutes: Int = 30) {
        if (pkg.isBlank() || pkg == packageName) return
        temporaryAllowed[pkg] = System.currentTimeMillis() + minutes * 60000L
    }

    fun allowNextForeground(seconds: Int = 15) {
        allowNextForegroundUntil = System.currentTimeMillis() + seconds * 1000L
    }

    private fun isTemporarilyAllowed(pkg: String): Boolean {
        val now = System.currentTimeMillis()
        val until = temporaryAllowed[pkg] ?: return false
        if (now <= until) return true
        temporaryAllowed.remove(pkg)
        return false
    }

    private fun consumeExitAllowance(pkg: String): Boolean {
        val now = System.currentTimeMillis()
        if (now > allowNextForegroundUntil) {
            allowNextForegroundUntil = 0L
            return false
        }
        allowNextForegroundUntil = 0L
        allowTemporarily(pkg)
        return true
    }

    fun restoreLockOverlay() {
        if (LockEngine.isLockActive(p)) overlay.showLock()
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        try {
            p.log(AppEvent(System.currentTimeMillis(), EventType.ACC_OFF, ""))
        } catch (_: Exception) {
        }
        overlay.destroy()
        instance = null
        super.onDestroy()
    }
}
