package com.sleepguard.app.ui

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.core.content.FileProvider
import com.sleepguard.app.data.AppEvent
import com.sleepguard.app.data.EventType
import com.sleepguard.app.data.NightSession
import com.sleepguard.app.data.Prefs
import java.io.File
import java.io.FileOutputStream
import java.util.Date

/** 生成「昨晚睡眠守护报告」图片卡片并调起系统分享 */
object ReportCard {

    private const val W = 1080
    private const val H = 1560

    fun share(activity: Activity, night: NightSession, consecutive: Int, p: Prefs) {
        try {
            val bmp = render(night, consecutive, p)
            val dir = File(activity.cacheDir, "reports")
            dir.mkdirs()
            val f = File(dir, "sleep_report_${night.date}.png")
            FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", f)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, "我的昨晚睡眠守护报告：${if (night.success) "✅ 全程守护成功" else "⚠️ 有中断/解锁"}，连续守护${consecutive}天")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            activity.startActivity(Intent.createChooser(intent, "分享报告卡给监督伙伴"))
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun render(night: NightSession, consecutive: Int, p: Prefs): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // 背景：深夜渐变
        paint.shader = LinearGradient(0f, 0f, 0f, H.toFloat(), Color.parseColor("#0B1120"), Color.parseColor("#1E1B4B"), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), paint)
        paint.shader = null

        // 星星点缀
        paint.color = Color.parseColor("#66FFFFFF")
        val stars = listOf(
            90 to 140, 300 to 80, 560 to 120, 820 to 90, 980 to 180,
            150 to 320, 940 to 420, 60 to 620, 1010 to 720
        )
        stars.forEach { (x, y) -> c.drawCircle(x.toFloat(), y.toFloat(), 3f, paint) }

        // 月亮
        paint.color = Color.parseColor("#FCD34D")
        c.drawCircle(W / 2f, 300f, 110f, paint)
        paint.color = Color.parseColor("#0B1120")
        c.drawCircle(W / 2f + 45f, 270f, 95f, paint)

        // 标题
        paint.color = Color.WHITE
        paint.textSize = 64f
        paint.textAlign = Paint.Align.CENTER
        paint.isFakeBoldText = true
        c.drawText("睡眠守护报告", W / 2f, 520f, paint)
        paint.isFakeBoldText = false
        paint.textSize = 40f
        paint.color = Color.parseColor("#94A3B8")
        c.drawText("${night.date} 晚", W / 2f, 580f, paint)

        // 结果徽章
        paint.textSize = 56f
        paint.isFakeBoldText = true
        if (night.success) {
            paint.color = Color.parseColor("#34D399")
            c.drawText("✅ 全程守护成功", W / 2f, 690f, paint)
        } else {
            paint.color = Color.parseColor("#F87171")
            c.drawText("⚠️ 存在中断或解锁", W / 2f, 690f, paint)
        }
        paint.isFakeBoldText = false

        // 数据区
        paint.textAlign = Paint.Align.LEFT
        val left = 120f
        var y = 800f
        fun row(label: String, value: String, warn: Boolean = false) {
            paint.textSize = 38f
            paint.color = Color.parseColor("#94A3B8")
            c.drawText(label, left, y, paint)
            paint.color = if (warn) Color.parseColor("#F87171") else Color.WHITE
            paint.textSize = 42f
            c.drawText(value, left + 380f, y, paint)
            y += 96f
        }

        val tfmt = { ts: Long -> if (ts <= 0) "--" else Prefs.fmt.format(Date(ts)).substring(11) }
        row("锁定开始", tfmt(night.startTs))
        row("锁定解除", tfmt(night.endTs))
        row("临时解锁", "${night.unlockCount} 次 / 共 ${night.unlockMinutes} 分钟", night.unlockCount > 0)
        row("监控中断", "${night.interruptions} 次", night.interruptions > 0)
        row("连续守护", "$consecutive 天")

        // 当晚关键事件留痕
        paint.textSize = 34f
        paint.color = Color.parseColor("#94A3B8")
        c.drawText("当晚留痕", left, y, paint)
        y += 66f
        val nightEvents = p.events().filter {
            it.time >= night.startTs - 60000 && (night.endTs <= 0 || it.time <= night.endTs + 60000) &&
                    (it.type == EventType.UNLOCK || it.type == EventType.GAP || it.type == EventType.BOOT ||
                            it.type == EventType.TIME_CHANGED || it.type == EventType.UNLOCK_FAIL)
        }.take(6)
        if (nightEvents.isEmpty()) {
            paint.color = Color.parseColor("#64748B")
            c.drawText("无任何异常，一夜安眠", left, y, paint)
            y += 66f
        } else {
            paint.color = Color.parseColor("#FCD34D")
            nightEvents.forEach { e: AppEvent ->
                val t = Prefs.fmt.format(Date(e.time)).substring(11)
                val line = if (e.detail.isEmpty()) "· $t ${e.type}" else "· $t ${e.type}（${e.detail}）"
                c.drawText(line.take(34), left, y, paint)
                y += 62f
            }
        }

        // 底部标语
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 32f
        paint.color = Color.parseColor("#64748B")
        c.drawText("本报告由本机离线生成 · 与监督伙伴共勉", W / 2f, H - 120f, paint)
        c.drawText("—— 睡眠守护 App ——", W / 2f, H - 60f, paint)

        return bmp
    }
}