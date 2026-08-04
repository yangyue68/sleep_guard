package com.sleepguard.app.ui

import android.app.AlertDialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.sleepguard.app.R
import com.sleepguard.app.data.Prefs
import com.sleepguard.app.data.Ward
import com.sleepguard.app.totp.Totp

/** 「守护」页：我守护的人 + 实时动态口令（监护人角色） */
class GuardFragment : Fragment() {

    private val handler = Handler(Looper.getMainLooper())
    private var ticker: Runnable? = null
    private var wardViews = mutableListOf<Pair<Ward, Pair<TextView, TextView>>>()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.fragment_guard, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        view.findViewById<Button>(R.id.btnAddWard).setOnClickListener { showAddDialog() }
    }

    override fun onResume() {
        super.onResume()
        refreshList()
        startTicker()
    }

    override fun onPause() {
        super.onPause()
        ticker?.let { handler.removeCallbacks(it) }
    }

    private fun refreshList() {
        val view = view ?: return
        val ctx = requireContext()
        val list = view.findViewById<LinearLayout>(R.id.wardList)
        val empty = view.findViewById<TextView>(R.id.tvEmptyWards)
        list.removeAllViews()
        wardViews.clear()

        val wards = Prefs(ctx).wards()
        empty.visibility = if (wards.isEmpty()) View.VISIBLE else View.GONE

        wards.forEach { w ->
            val row = LayoutInflater.from(ctx).inflate(R.layout.item_ward, list, false)
            val tvName = row.findViewById<TextView>(R.id.tvWardName)
            val tvCode = row.findViewById<TextView>(R.id.tvWardCode)
            val tvTimer = row.findViewById<TextView>(R.id.tvWardTimer)
            tvName.text = w.name
            wardViews.add(w to (tvCode to tvTimer))
            fun confirmDelete() {
                AlertDialog.Builder(ctx)
                    .setTitle("删除守护对象")
                    .setMessage("确定不再守护「${w.name}」吗？如果TA的手机仍把你列为监护人，锁屏期间TA将无法从你这里拿到口令。")
                    .setPositiveButton("删除") { _, _ ->
                        Prefs(ctx).removeWard(w.id)
                        refreshList()
                    }
                    .setNegativeButton("取消", null)
                    .show()
            }
            row.findViewById<Button>(R.id.btnDelWard).setOnClickListener {
                confirmDelete()
            }
            row.setOnLongClickListener {
                confirmDelete()
                true
            }
            list.addView(row)
        }
        updateCodes()
    }

    private fun startTicker() {
        val t = object : Runnable {
            override fun run() {
                updateCodes()
                handler.postDelayed(this, 1000)
            }
        }
        ticker = t
        handler.post(t)
    }

    private fun updateCodes() {
        val remain = Totp.remainSeconds()
        wardViews.forEach { (w, views) ->
            val (tvCode, tvTimer) = views
            try {
                val c = Totp.code(w.secret)
                tvCode.text = "${c.substring(0, 3)} ${c.substring(3)}"
                tvTimer.text = "${remain}s"
            } catch (e: Exception) {
                tvCode.text = "绑定码无效"
                tvTimer.text = ""
            }
        }
    }

    private fun showAddDialog() {
        val ctx = requireContext()
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 8)
        }
        val etName = EditText(ctx).apply { hint = "对方称呼（如：老婆/老王）" }
        val etCode = EditText(ctx).apply { hint = "对方提供的绑定码（含空格均可）" }
        layout.addView(etName)
        layout.addView(etCode)

        AlertDialog.Builder(ctx)
            .setTitle("添加守护对象")
            .setView(layout)
            .setPositiveButton("添加") { _, _ ->
                val name = etName.text.toString().trim()
                val code = etCode.text.toString().replace(" ", "").uppercase()
                when {
                    name.isEmpty() -> Toast.makeText(ctx, "请填写称呼", Toast.LENGTH_SHORT).show()
                    !Totp.isValidSecret(code) -> Toast.makeText(ctx, "绑定码格式不正确，请与对方核对", Toast.LENGTH_LONG).show()
                    else -> {
                        Prefs(ctx).addWard(name, code)
                        refreshList()
                        Toast.makeText(ctx, "已添加，TA随时可向你求助口令", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }
}
