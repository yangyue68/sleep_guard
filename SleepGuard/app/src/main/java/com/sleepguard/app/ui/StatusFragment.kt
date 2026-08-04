package com.sleepguard.app.ui

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.sleepguard.app.R
import com.sleepguard.app.data.Prefs
import com.sleepguard.app.service.GuardService
import com.sleepguard.app.service.LockAccessibilityService
import com.sleepguard.app.util.LockEngine

class StatusFragment : Fragment() {

    private val handler = Handler(Looper.getMainLooper())
    private var ticker: Runnable? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.fragment_status, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val ctx = requireContext()

        view.findViewById<TextView>(R.id.tvHealthA11y).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        view.findViewById<TextView>(R.id.tvHealthService).setOnClickListener {
            GuardService.start(ctx)
            Toast.makeText(ctx, "已尝试拉起守护服务", Toast.LENGTH_SHORT).show()
            view.postDelayed({ refresh() }, 800)
        }
        view.findViewById<TextView>(R.id.tvHealthAdmin).setOnClickListener {
            if (!Prefs(ctx).onboardingDone) {
                startActivity(Intent(ctx, OnboardingActivity::class.java))
            }
        }
        view.findViewById<Button>(R.id.btnPreview).setOnClickListener {
            val svc = LockAccessibilityService.instance
            if (svc == null) {
                Toast.makeText(ctx, "请先开启无障碍服务（状态页第①项）", Toast.LENGTH_LONG).show()
            } else {
                svc.previewLock()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
        startTicker()
    }

    override fun onPause() {
        super.onPause()
        ticker?.let { handler.removeCallbacks(it) }
    }

    private fun startTicker() {
        val t = object : Runnable {
            override fun run() {
                refreshStatusTexts()
                handler.postDelayed(this, 1000)
            }
        }
        ticker = t
        handler.post(t)
    }

    private fun refresh() {
        refreshStatusTexts()
        refreshHealth()
    }

    private fun refreshStatusTexts() {
        if (!isAdded) return
        val view = view ?: return
        val ctx = requireContext()
        val p = Prefs(ctx)
        val tvBig = view.findViewById<TextView>(R.id.tvBigStatus)
        val tvCountdown = view.findViewById<TextView>(R.id.tvCountdown)
        val tvSchedule = view.findViewById<TextView>(R.id.tvSchedule)

        tvSchedule.text = "今晚锁定 ${LockEngine.formatMin(p.startMin)} — 次日 ${LockEngine.formatMin(p.endMin)}" +
                " · 临时解锁时长 ${p.unlockMinutes} 分钟"

        val now = System.currentTimeMillis()
        when {
            now < p.unlockUntil -> {
                val left = (p.unlockUntil - now) / 60000 + 1
                tvBig.text = "⏱ 临时解锁中"
                tvBig.setTextColor(ContextCompat.getColor(ctx, R.color.accent))
                tvCountdown.text = "剩余约 ${left} 分钟，到期自动恢复锁定"
            }
            LockEngine.isLockActive(p) -> {
                tvBig.text = "🔒 锁定中"
                tvBig.setTextColor(ContextCompat.getColor(ctx, R.color.warn))
                val remain = LockEngine.lockRemainMillis(p)
                tvCountdown.text = "距解除还有 ${remain / 3600000} 小时 ${remain % 3600000 / 60000} 分"
            }
            else -> {
                tvBig.text = "😌 守护待命中"
                tvBig.setTextColor(ContextCompat.getColor(ctx, R.color.ok))
                val until = LockEngine.millisUntilNextLock(p)
                tvCountdown.text = if (until > 0) {
                    "距今晚锁定还有 ${until / 3600000} 小时 ${until % 3600000 / 60000} 分"
                } else "近期无锁定计划"
            }
        }
    }

    private fun refreshHealth() {
        if (!isAdded) return
        val view = view ?: return
        val ctx = requireContext()
        val a11y = OnboardingActivity.isA11yEnabled(ctx) && LockAccessibilityService.instance != null
        val service = GuardService.running
        val admin = OnboardingActivity.isAdminActive(ctx)

        fun set(id: Int, label: String, ok: Boolean) {
            val tv = view.findViewById<TextView>(id)
            tv.text = if (ok) "$label：✅ 正常" else "$label：❌ 异常（点击修复）"
            tv.setTextColor(ContextCompat.getColor(ctx, if (ok) R.color.ok else R.color.warn))
        }
        set(R.id.tvHealthA11y, "无障碍服务", a11y)
        set(R.id.tvHealthService, "守护服务", service)
        set(R.id.tvHealthAdmin, "设备管理员", admin)
    }
}