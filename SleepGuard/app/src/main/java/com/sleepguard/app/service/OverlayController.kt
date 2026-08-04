package com.sleepguard.app.service

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.sleepguard.app.R
import com.sleepguard.app.data.AppEvent
import com.sleepguard.app.data.EventType
import com.sleepguard.app.data.Prefs
import com.sleepguard.app.data.Ward
import com.sleepguard.app.totp.Totp
import com.sleepguard.app.ui.MindfulnessView
import com.sleepguard.app.ui.TorchPermissionActivity
import com.sleepguard.app.util.LockEngine
import com.sleepguard.app.util.TorchController

/** 管理无障碍服务的悬浮窗：锁定页 + 紧急解锁页（无需悬浮窗权限，系统级可靠） */
class OverlayController(private val service: LockAccessibilityService) {

    private val wm = service.getSystemService(WindowManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var lockView: View? = null
    private var unlockView: View? = null
    private var mindfulnessOverlay: View? = null
    private var mindfulnessTicker: Runnable? = null
    private var guardCodesOverlay: View? = null
    private var guardCodesTicker: Runnable? = null
    private var guardCodeRows = mutableListOf<Pair<Ward, Pair<TextView, TextView>>>()
    private var previewMode = false
    private var clockRunning = false

    val isLockShowing get() = lockView != null
    val isUnlockShowing get() = unlockView != null
    val isMindfulnessShowing get() = mindfulnessOverlay != null
    val isGuardCodesShowing get() = guardCodesOverlay != null

    // ---------------- 锁定页 ----------------

    fun showLock(preview: Boolean = false) {
        if (lockView != null || unlockView != null || mindfulnessOverlay != null || guardCodesOverlay != null) return
        previewMode = preview
        val p = Prefs(service)
        val ctx = ContextThemeWrapper(service, R.style.Theme_SleepGuard)
        val v = LayoutInflater.from(ctx).inflate(R.layout.overlay_lock, null)

        v.findViewById<TextView>(R.id.tvSelfMsg).text = p.selfMessage

        v.findViewById<Button>(R.id.btnOverlayDial).setOnClickListener {
            openDialer()
            hideLock()
        }
        v.findViewById<Button>(R.id.btnOverlaySms).setOnClickListener { openSms() }
        v.findViewById<Button>(R.id.btnOverlayCamera).setOnClickListener { openCamera() }
        v.findViewById<Button>(R.id.btnOverlayUnlock).setOnClickListener { showUnlock() }
        v.findViewById<Button>(R.id.btnOverlayGuardCodes).setOnClickListener { showGuardCodes() }
        v.findViewById<Button>(R.id.btnOverlayMindfulness).setOnClickListener { showMindfulness() }
        val btnTorch = v.findViewById<Button>(R.id.btnOverlayTorch)
        refreshTorchButton(btnTorch)
        btnTorch.setOnClickListener {
            if (!TorchController.hasPermission(service)) {
                val intent = Intent(service, TorchPermissionActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                service.allowNextForeground()
                hideLock()
                service.startActivity(intent)
            } else if (!TorchController.hasFlash(service)) {
                toast("此设备没有可用的闪光灯")
            } else {
                val enabled = !TorchController.isEnabled
                if (TorchController.setEnabled(service, enabled)) {
                    refreshTorchButton(btnTorch)
                    toast(if (enabled) "手电筒已打开" else "手电筒已关闭")
                } else {
                    toast("手电筒操作失败，请稍后重试")
                }
            }
        }

        val btnClose = v.findViewById<Button>(R.id.btnClosePreview)
        if (preview) {
            btnClose.visibility = View.VISIBLE
            btnClose.setOnClickListener { hideLock() }
            handler.postDelayed({ hideLock() }, 5000)
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        try {
            wm.addView(v, lp)
            lockView = v
            startClock(v)
        } catch (_: Exception) {
        }
    }

    fun hideLock() {
        clockRunning = false
        lockView?.let {
            try {
                wm.removeView(it)
            } catch (_: Exception) {
            }
        }
        lockView = null
    }

    private fun startClock(v: View) {
        clockRunning = true
        val tv = v.findViewById<TextView>(R.id.tvLockCountdown)
        val tick = object : Runnable {
            override fun run() {
                if (!clockRunning) return
                val p = Prefs(service)
                if (previewMode) {
                    tv.text = "（预览模式，5秒后自动关闭）"
                } else {
                    val remain = LockEngine.lockRemainMillis(p)
                    val h = remain / 3600000
                    val m = remain % 3600000 / 60000
                    tv.text = "距解除锁定还有 ${h}小时${m}分"
                }
                handler.postDelayed(this, 1000)
            }
        }
        handler.post(tick)
    }

    private fun refreshTorchButton(button: Button) {
        button.setText(
            if (TorchController.isEnabled) R.string.lock_btn_torch_off
            else R.string.lock_btn_torch_on
        )
    }

    private fun openDialer() {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            service.startActivity(intent)
        } catch (_: Exception) {
            toast("无法打开电话应用，请从系统电话入口拨号")
        }
    }

    private fun openSms() {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_APP_MESSAGING)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val fallback = Intent(Intent.ACTION_VIEW, Uri.parse("sms:")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        openAppExit(intent, fallback, "无法打开短信应用")
    }

    private fun openCamera() {
        val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val fallback = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        openAppExit(intent, fallback, "无法打开相机应用")
    }

    private fun openAppExit(intent: Intent, fallback: Intent, error: String) {
        try {
            allowIntentTarget(intent)
            service.allowNextForeground()
            service.startActivity(intent)
            hideLock()
        } catch (_: Exception) {
            try {
                allowIntentTarget(fallback)
                service.allowNextForeground()
                service.startActivity(fallback)
                hideLock()
            } catch (_: Exception) {
                toast(error)
            }
        }
    }

    private fun allowIntentTarget(intent: Intent) {
        val resolveInfo = service.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        resolveInfo?.activityInfo?.packageName?.let { service.allowTemporarily(it) }
    }

    // ---------------- 动态码管理页 ----------------

    private fun showGuardCodes() {
        if (guardCodesOverlay != null) return
        val ctx = ContextThemeWrapper(service, R.style.Theme_SleepGuard)
        val v = LayoutInflater.from(ctx).inflate(R.layout.overlay_guard_codes, null)
        val list = v.findViewById<LinearLayout>(R.id.overlayWardCodeList)
        val tip = v.findViewById<TextView>(R.id.tvGuardCodesTip)
        val wards = Prefs(service).wards()

        guardCodeRows.clear()
        if (wards.isEmpty()) {
            tip.text = "还没有守护对象。\n请在非锁定时段到「守护」页添加对方提供的绑定码。"
        } else {
            tip.text = "请把对应的 6 位动态码电话告诉对方。"
            wards.forEach { ward ->
                val row = LayoutInflater.from(ctx).inflate(R.layout.row_overlay_ward_code, list, false)
                row.findViewById<TextView>(R.id.tvOverlayWardName).text = ward.name
                val code = row.findViewById<TextView>(R.id.tvOverlayWardCode)
                val timer = row.findViewById<TextView>(R.id.tvOverlayWardTimer)
                guardCodeRows.add(ward to (code to timer))
                list.addView(row)
            }
        }

        v.findViewById<Button>(R.id.btnExitGuardCodes).setOnClickListener {
            hideGuardCodes()
            if (LockEngine.isLockActive(Prefs(service))) showLock()
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        try {
            wm.addView(v, lp)
            guardCodesOverlay = v
            hideLock()
            startGuardCodesTicker()
        } catch (_: Exception) {
        }
    }

    private fun startGuardCodesTicker() {
        val ticker = object : Runnable {
            override fun run() {
                if (guardCodesOverlay == null) return
                val remain = Totp.remainSeconds()
                guardCodeRows.forEach { (ward, views) ->
                    val (codeView, timerView) = views
                    try {
                        val code = Totp.code(ward.secret)
                        codeView.text = "${code.substring(0, 3)} ${code.substring(3)}"
                        timerView.text = "${remain}s"
                    } catch (_: Exception) {
                        codeView.text = "绑定码无效"
                        timerView.text = ""
                    }
                }
                handler.postDelayed(this, 1000)
            }
        }
        guardCodesTicker = ticker
        handler.post(ticker)
    }

    private fun hideGuardCodes() {
        guardCodesTicker?.let { handler.removeCallbacks(it) }
        guardCodesTicker = null
        guardCodeRows.clear()
        guardCodesOverlay?.let {
            try {
                wm.removeView(it)
            } catch (_: Exception) {
            }
        }
        guardCodesOverlay = null
    }

    // ---------------- 正念冥想页 ----------------

    private fun showMindfulness() {
        if (mindfulnessOverlay != null) return
        val ctx = ContextThemeWrapper(service, R.style.Theme_SleepGuard)
        val v = LayoutInflater.from(ctx).inflate(R.layout.overlay_mindfulness, null)
        val animation = v.findViewById<MindfulnessView>(R.id.mindfulnessView)
        val phase = v.findViewById<TextView>(R.id.tvMindfulnessPhase)

        v.findViewById<Button>(R.id.btnExitMindfulness).setOnClickListener {
            hideMindfulness()
            if (LockEngine.isLockActive(Prefs(service))) showLock()
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        try {
            wm.addView(v, lp)
            mindfulnessOverlay = v
            hideLock()
            val ticker = object : Runnable {
                override fun run() {
                    if (mindfulnessOverlay == null) return
                    phase.text = animation.phaseText()
                    handler.postDelayed(this, 200)
                }
            }
            mindfulnessTicker = ticker
            handler.post(ticker)
        } catch (_: Exception) {
        }
    }

    private fun hideMindfulness() {
        mindfulnessTicker?.let { handler.removeCallbacks(it) }
        mindfulnessTicker = null
        mindfulnessOverlay?.let {
            try {
                wm.removeView(it)
            } catch (_: Exception) {
            }
        }
        mindfulnessOverlay = null
    }

    fun hideWhenUnlocked() {
        TorchController.setEnabled(service, false)
        hideUnlock()
        hideGuardCodes()
        hideMindfulness()
        hideLock()
    }

    // ---------------- 紧急解锁页 ----------------

    fun showUnlock() {
        if (unlockView != null) return
        val p = Prefs(service)
        val ctx = ContextThemeWrapper(service, R.style.Theme_SleepGuard)
        val v = LayoutInflater.from(ctx).inflate(R.layout.overlay_unlock, null)
        val rows = v.findViewById<LinearLayout>(R.id.guardianRows)
        val tvTip = v.findViewById<TextView>(R.id.tvUnlockTip)
        var firstCodeInput: EditText? = null

        val guardians = p.guardians()
        if (guardians.isEmpty()) {
            tvTip.text = service.getString(R.string.unlock_empty)
        } else {
            // 读取30分钟内已完成的验证进度
            var (since, doneIds) = p.getUnlockProgress()
            if (since == 0L || System.currentTimeMillis() - since > 30 * 60000L) {
                since = System.currentTimeMillis()
                doneIds = mutableSetOf()
                p.saveUnlockProgress(since, doneIds)
            }
            val finalSince = since
            val required = requiredGuardianApprovals(guardians.size)
            tvTip.text = "已绑定 ${guardians.size} 位监护人，需验证其中 ${required} 位（进度30分钟内有效）\n请逐个电话联系监护人，让TA在自己手机的「守护」页读出口令"

            guardians.forEach { g ->
                val row = LayoutInflater.from(ctx).inflate(R.layout.row_guardian_code, rows, false)
                val tvName = row.findViewById<TextView>(R.id.tvRowName)
                val etCode = row.findViewById<EditText>(R.id.etRowCode)
                val btnVerify = row.findViewById<Button>(R.id.btnRowVerify)
                val tvStatus = row.findViewById<TextView>(R.id.tvRowStatus)
                tvName.text = g.name
                if (firstCodeInput == null) firstCodeInput = etCode

                fun markDone() {
                    etCode.isEnabled = false
                    btnVerify.isEnabled = false
                    tvStatus.text = "✅ 已验证"
                    tvStatus.setTextColor(0xFF34D399.toInt())
                }

                if (doneIds.contains(g.id)) markDone()

                btnVerify.setOnClickListener {
                    val input = etCode.text.toString()
                    if (Totp.verify(g.secret, input)) {
                        val (_, ids) = p.getUnlockProgress()
                        ids.add(g.id)
                        p.saveUnlockProgress(finalSince, ids)
                        markDone()
                        if (ids.size >= required) {
                            grantUnlock(p)
                        } else {
                            val left = required - ids.size
                            toast("验证成功，还需 ${left} 位监护人口令")
                        }
                    } else {
                        tvStatus.text = "❌ 口令错误，请核对后重试"
                        tvStatus.setTextColor(0xFFF87171.toInt())
                        p.log(AppEvent(System.currentTimeMillis(), EventType.UNLOCK_FAIL, g.name))
                    }
                }
                rows.addView(row)
            }
        }

        v.findViewById<Button>(R.id.btnCancelUnlock).setOnClickListener { cancelUnlock() }
        // 返回键 = 取消
        val root = v.findViewById<LinearLayout>(R.id.unlockRoot)
        root.isFocusableInTouchMode = true
        root.requestFocus()
        root.setOnKeyListener { _, keyCode, _ ->
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                cancelUnlock()
                true
            } else false
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        try {
            wm.addView(v, lp)
            unlockView = v
            hideLock()
            firstCodeInput?.let { showKeyboard(it) }
        } catch (_: Exception) {
        }
    }

    private fun requiredGuardianApprovals(total: Int): Int = if (total <= 1) total else total - 1

    private fun showKeyboard(input: EditText) {
        input.postDelayed({
            input.requestFocus()
            val imm = service.getSystemService(InputMethodManager::class.java)
            imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }, 200)
    }

    private fun grantUnlock(p: Prefs) {
        val now = System.currentTimeMillis()
        p.unlockUntil = now + p.unlockMinutes * 60000L
        p.clearUnlockProgress()
        p.log(AppEvent(now, EventType.UNLOCK, "临时解锁${p.unlockMinutes}分钟"))
        hideUnlock()
        hideLock()
        toast("已临时解锁 ${p.unlockMinutes} 分钟，到期自动恢复锁定")
    }

    fun hideUnlock() {
        unlockView?.let {
            try {
                wm.removeView(it)
            } catch (_: Exception) {
            }
        }
        unlockView = null
    }

    /** 解锁流程中途切到别的App：取消解锁界面（进度仍保留30分钟） */
    fun cancelUnlock() {
        hideUnlock()
        if (LockEngine.isLockActive(Prefs(service))) showLock()
    }

    fun destroy() {
        TorchController.setEnabled(service, false)
        hideUnlock()
        hideGuardCodes()
        hideMindfulness()
        hideLock()
    }

    private fun toast(msg: String) {
        handler.post { Toast.makeText(service, msg, Toast.LENGTH_LONG).show() }
    }
}
