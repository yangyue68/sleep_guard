package com.sleepguard.app.ui

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import android.widget.ArrayAdapter
import androidx.fragment.app.Fragment
import com.sleepguard.app.R
import com.sleepguard.app.data.AppEvent
import com.sleepguard.app.data.EventType
import com.sleepguard.app.data.Guardian
import com.sleepguard.app.data.Prefs
import com.sleepguard.app.totp.Totp
import com.sleepguard.app.util.LockEngine

/** 设置页：锁定时段/重复日/解锁时长/提醒语/监护人。锁定时段内全部只读。 */
class SettingsFragment : Fragment() {

    private lateinit var p: Prefs
    private val dayLabels = arrayOf("一", "二", "三", "四", "五", "六", "日")
    private val dayButtons = mutableListOf<Button>()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.fragment_settings, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        p = Prefs(requireContext())

        // 重复日按钮
        val daysRow = view.findViewById<LinearLayout>(R.id.daysRow)
        dayLabels.forEachIndexed { i, label ->
            val b = Button(requireContext())
            b.text = label
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            lp.marginEnd = 4
            b.layoutParams = lp
            b.setOnClickListener {
                if (lockedCheck()) return@setOnClickListener
                p.daysMask = p.daysMask xor (1 shl i)
                logChange("重复日")
                refreshDays()
            }
            dayButtons.add(b)
            daysRow.addView(b)
        }

        view.findViewById<Button>(R.id.btnEditTime).setOnClickListener {
            if (lockedCheck()) return@setOnClickListener
            showTimeDropdownDialog("选择开始锁定时间（晚上）", p.startMin) { start ->
                p.startMin = start
                showTimeDropdownDialog("选择解除时间（早晨）", p.endMin) { end ->
                    p.endMin = end
                    logChange("锁定时段")
                    refreshAll()
                }
            }
        }

        view.findViewById<RadioButton>(R.id.rb10).setOnClickListener { setUnlockMin(10) }
        view.findViewById<RadioButton>(R.id.rb15).setOnClickListener { setUnlockMin(15) }
        view.findViewById<RadioButton>(R.id.rb30).setOnClickListener { setUnlockMin(30) }

        val etMsg = view.findViewById<EditText>(R.id.etMessage)
        etMsg.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                val v = etMsg.text.toString().trim()
                if (v.isNotEmpty() && v != p.selfMessage) {
                    if (!LockEngine.isLockActive(p)) {
                        p.selfMessage = v
                        logChange("提醒语")
                        Toast.makeText(context, "已保存", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        view.findViewById<Button>(R.id.btnAddGuardian).setOnClickListener {
            if (lockedCheck()) return@setOnClickListener
            if (p.guardians().size >= 5) {
                Toast.makeText(context, "最多绑定5位监护人", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val et = EditText(requireContext()).apply { hint = "监护人称呼（如：老婆/老爸）" }
            AlertDialog.Builder(requireContext())
                .setTitle("添加监护人")
                .setView(et)
                .setPositiveButton("生成绑定码") { _, _ ->
                    val name = et.text.toString().trim()
                    if (name.isEmpty()) {
                        Toast.makeText(context, "请填写称呼", Toast.LENGTH_SHORT).show()
                        return@setPositiveButton
                    }
                    val g = p.addGuardian(name, Totp.generateSecret())
                    p.log(AppEvent(System.currentTimeMillis(), EventType.GUARDIAN_ADD, name))
                    refreshGuardians()
                    showBindingDialog(g)
                }
                .setNegativeButton("取消", null)
                .show()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshAll()
    }

    // ---------------- 刷新 ----------------

    private fun refreshAll() {
        val view = view ?: return
        refreshTimeRange(view)
        refreshDays()
        refreshUnlockRadio(view)
        refreshGuardians()
        refreshLockState(view)
    }

    private fun refreshTimeRange(view: View) {
        view.findViewById<TextView>(R.id.tvTimeRange).text =
            "${LockEngine.formatMin(p.startMin)} — ${LockEngine.formatMin(p.endMin)}"
    }

    private fun showTimeDropdownDialog(title: String, currentMin: Int, onPicked: (Int) -> Unit) {
        val ctx = requireContext()
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }

        val hourSpinner = Spinner(ctx)
        val minuteSpinner = Spinner(ctx)
        hourSpinner.adapter = ArrayAdapter(
            ctx,
            android.R.layout.simple_spinner_dropdown_item,
            (0..23).map { it.toString().padStart(2, '0') }
        )
        minuteSpinner.adapter = ArrayAdapter(
            ctx,
            android.R.layout.simple_spinner_dropdown_item,
            (0..59).map { it.toString().padStart(2, '0') }
        )
        hourSpinner.setSelection(currentMin / 60)
        minuteSpinner.setSelection(currentMin % 60)

        layout.addView(TextView(ctx).apply {
            text = "小时"
            textSize = 14f
            setTextColor(android.graphics.Color.WHITE)
        })
        layout.addView(hourSpinner)
        layout.addView(TextView(ctx).apply {
            text = "分钟"
            textSize = 14f
            setTextColor(android.graphics.Color.WHITE)
            setPadding(0, 18, 0, 0)
        })
        layout.addView(minuteSpinner)

        AlertDialog.Builder(ctx)
            .setTitle(title)
            .setView(layout)
            .setPositiveButton("确定") { _, _ ->
                onPicked(hourSpinner.selectedItemPosition * 60 + minuteSpinner.selectedItemPosition)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun refreshDays() {
        dayButtons.forEachIndexed { i, b ->
            val on = p.daysMask and (1 shl i) != 0
            b.alpha = if (on) 1f else 0.35f
        }
    }

    private fun refreshUnlockRadio(view: View) {
        when (p.unlockMinutes) {
            10 -> view.findViewById<RadioButton>(R.id.rb10).isChecked = true
            30 -> view.findViewById<RadioButton>(R.id.rb30).isChecked = true
            else -> view.findViewById<RadioButton>(R.id.rb15).isChecked = true
        }
    }

    private fun refreshGuardians() {
        val view = view ?: return
        val ctx = context ?: return
        val list = view.findViewById<LinearLayout>(R.id.guardianList)
        list.removeAllViews()
        p.guardians().forEach { g ->
            val row = LayoutInflater.from(ctx).inflate(R.layout.item_guardian, list, false)
            row.findViewById<TextView>(R.id.tvGuardianName).text = g.name
            row.findViewById<TextView>(R.id.tvGuardianSince).text =
                "绑定于 ${Prefs.fmt.format(java.util.Date(g.createdAt))}"
            row.findViewById<Button>(R.id.btnShowCode).setOnClickListener { showBindingDialog(g) }
            row.findViewById<Button>(R.id.btnDelGuardian).setOnClickListener {
                if (lockedCheck()) return@setOnClickListener
                AlertDialog.Builder(ctx)
                    .setTitle("删除监护人")
                    .setMessage("删除后，紧急解锁将不再需要「${g.name}」的口令。确定删除？")
                    .setPositiveButton("删除") { _, _ ->
                        p.removeGuardian(g.id)
                        p.log(AppEvent(System.currentTimeMillis(), EventType.GUARDIAN_DEL, g.name))
                        refreshGuardians()
                    }
                    .setNegativeButton("取消", null)
                    .show()
            }
            list.addView(row)
        }
    }

    /** 锁定时段内：横幅 + 全部控件禁用 */
    private fun refreshLockState(view: View) {
        val locked = LockEngine.isLockActive(p)
        view.findViewById<TextView>(R.id.tvLockBanner).visibility = if (locked) View.VISIBLE else View.GONE
        setEnabledRecursive(view.findViewById(R.id.settingsRoot), !locked)
    }

    private fun setEnabledRecursive(v: View, enabled: Boolean) {
        if (v.id == R.id.tvLockBanner) return
        if (v is Button || v is EditText || v is RadioButton) {
            v.isEnabled = enabled
            v.alpha = if (enabled) 1f else 0.5f
        }
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) setEnabledRecursive(v.getChildAt(i), enabled)
        }
    }

    // ---------------- 逻辑 ----------------

    private fun lockedCheck(): Boolean {
        if (LockEngine.isLockActive(p)) {
            Toast.makeText(context, "🔒 锁定时段内无法修改设置", Toast.LENGTH_SHORT).show()
            return true
        }
        return false
    }

    private fun setUnlockMin(min: Int) {
        if (lockedCheck()) {
            view?.let { refreshUnlockRadio(it) }
            return
        }
        p.unlockMinutes = min
        logChange("解锁时长=${min}分钟")
    }

    private fun logChange(what: String) {
        p.log(AppEvent(System.currentTimeMillis(), EventType.SETTINGS, what))
    }

    // ---------------- 绑定码弹窗 ----------------

    private fun showBindingDialog(g: Guardian) {
        val ctx = context ?: return
        val v = LayoutInflater.from(ctx).inflate(R.layout.dialog_binding, null)
        val groupedCode = Totp.groupSecret(g.secret)
        v.findViewById<TextView>(R.id.tvBindCode).text = groupedCode
        v.findViewById<Button>(R.id.btnCopyBindCode).setOnClickListener {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("睡眠守护绑定码", groupedCode))
            Toast.makeText(ctx, "绑定码已复制", Toast.LENGTH_SHORT).show()
        }
        AlertDialog.Builder(ctx)
            .setTitle("「${g.name}」的绑定码")
            .setView(v)
            .setPositiveButton("我已转告", null)
            .show()
    }
}
