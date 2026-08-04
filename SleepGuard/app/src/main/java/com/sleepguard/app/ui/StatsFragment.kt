package com.sleepguard.app.ui

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.sleepguard.app.R
import com.sleepguard.app.data.Prefs

/** 「统计」页：连续天数、历史记录、事件留痕、报告卡分享 */
class StatsFragment : Fragment() {

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.fragment_stats, container, false)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val view = view ?: return
        val ctx = context ?: return
        val p = Prefs(ctx)

        view.findViewById<TextView>(R.id.tvStreak).text = p.consecutiveDays().toString()
        view.findViewById<TextView>(R.id.tvTotalNights).text = p.nights().count { it.success }.toString()

        val btnShare = view.findViewById<Button>(R.id.btnShareReport)
        btnShare.setOnClickListener {
            val night = p.nights().maxByOrNull { it.startTs }
            if (night == null) {
                Toast.makeText(ctx, "还没有守护记录，今晚开始第一晚吧", Toast.LENGTH_SHORT).show()
            } else {
                ReportCard.share(requireActivity(), night, p.consecutiveDays(), p)
            }
        }

        // 历史记录
        val nightList = view.findViewById<LinearLayout>(R.id.nightList)
        nightList.removeAllViews()
        val nights = p.nights().sortedByDescending { it.startTs }.take(14)
        if (nights.isEmpty()) {
            nightList.addView(makeText(ctx, "暂无记录", sub = true))
        }
        nights.forEach { n ->
            val icon = if (n.success) "✅" else "⚠️"
            val line = "$icon ${n.date}　临时解锁${n.unlockCount}次（共${n.unlockMinutes}分钟）　中断${n.interruptions}次"
            nightList.addView(makeText(ctx, line, sub = false, ok = n.success))
        }

        // 最近动态
        val eventList = view.findViewById<LinearLayout>(R.id.eventList)
        eventList.removeAllViews()
        val events = p.events().sortedByDescending { it.time }.take(15)
        if (events.isEmpty()) {
            eventList.addView(makeText(ctx, "暂无动态", sub = true))
        }
        events.forEach { e ->
            val time = Prefs.fmt.format(java.util.Date(e.time))
            val text = if (e.detail.isEmpty()) "$time　${e.type}" else "$time　${e.type}：${e.detail}"
            eventList.addView(makeText(ctx, text, sub = true))
        }
    }

    private fun makeText(ctx: android.content.Context, s: String, sub: Boolean, ok: Boolean = true): TextView {
        val tv = TextView(ctx)
        tv.text = s
        tv.textSize = if (sub) 12f else 14f
        tv.setTextColor(
            when {
                sub -> ContextCompat.getColor(ctx, R.color.text_sub)
                ok -> ContextCompat.getColor(ctx, R.color.text_main)
                else -> Color.parseColor("#FCD34D")
            }
        )
        tv.setPadding(0, 10, 0, 10)
        return tv
    }
}