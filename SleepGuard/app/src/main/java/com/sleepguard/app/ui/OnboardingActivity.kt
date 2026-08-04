package com.sleepguard.app.ui

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.sleepguard.app.R
import com.sleepguard.app.data.Prefs
import com.sleepguard.app.receiver.AdminReceiver
import com.sleepguard.app.service.GuardService
import com.sleepguard.app.service.LockAccessibilityService

/** 首次启动权限引导：逐项检查并跳转授权 */
class OnboardingActivity : AppCompatActivity() {

    companion object {
        fun isA11yEnabled(ctx: Context): Boolean {
            val cn = ComponentName(ctx, LockAccessibilityService::class.java)
            val enabled = Settings.Secure.getString(
                ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            return enabled.split(':').any {
                it.equals(cn.flattenToString(), ignoreCase = true) ||
                        it.equals(cn.flattenToShortString(), ignoreCase = true)
            }
        }

        fun isAdminActive(ctx: Context): Boolean {
            val dpm = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            return dpm.isAdminActive(ComponentName(ctx, AdminReceiver::class.java))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_onboarding)

        findViewById<Button>(R.id.btnA11y).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Toast.makeText(this, "请在列表中找到「睡眠守护」并开启", Toast.LENGTH_LONG).show()
        }

        findViewById<Button>(R.id.btnAdmin).setOnClickListener {
            val cn = ComponentName(this, AdminReceiver::class.java)
            val i = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            i.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, cn)
            i.putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "激活后：锁定时段内本应用无法被卸载，且到点可自动息屏。"
            )
            startActivity(i)
        }

        findViewById<Button>(R.id.btnNoti).setOnClickListener {
            if (Build.VERSION.SDK_INT >= 33) {
                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
            } else {
                val i = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                i.putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                startActivity(i)
            }
        }

        findViewById<Button>(R.id.btnBattery).setOnClickListener {
            try {
                val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                i.data = Uri.parse("package:$packageName")
                startActivity(i)
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }

        findViewById<Button>(R.id.btnMiui).setOnClickListener {
            // 优先尝试 MIUI 自启动管理页，失败则打开应用详情页
            val intents = listOf(
                Intent().setComponent(
                    ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")
                ),
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(Uri.parse("package:$packageName"))
            )
            var opened = false
            for (i in intents) {
                try {
                    startActivity(i)
                    opened = true
                    break
                } catch (_: Exception) {
                }
            }
            if (!opened) Toast.makeText(this, "请手动前往 设置→应用设置→睡眠守护", Toast.LENGTH_LONG).show()
            Toast.makeText(this, "请开启【自启动】，并将【省电策略】设为【无限制】", Toast.LENGTH_LONG).show()
        }

        findViewById<Button>(R.id.btnFinish).setOnClickListener {
            Prefs(this).onboardingDone = true
            GuardService.start(this)
            Toast.makeText(this, "设置完成！建议先去「设置」页绑定监护人", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        val a11y = isA11yEnabled(this)
        val admin = isAdminActive(this)
        val noti = NotificationManagerCompat.from(this).areNotificationsEnabled()
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val battery = pm.isIgnoringBatteryOptimizations(packageName)

        setStatus(R.id.statusA11y, a11y)
        setStatus(R.id.statusAdmin, admin)
        setStatus(R.id.statusNoti, noti)
        setStatus(R.id.statusBattery, battery)

        findViewById<Button>(R.id.btnFinish).isEnabled = a11y && admin
    }

    private fun setStatus(id: Int, ok: Boolean) {
        val tv = findViewById<TextView>(id)
        if (ok) {
            tv.text = "✅ 已开启"
            tv.setTextColor(ContextCompat.getColor(this, R.color.ok))
        } else {
            tv.text = "未开启"
            tv.setTextColor(ContextCompat.getColor(this, R.color.warn))
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refreshStatus()
    }
}