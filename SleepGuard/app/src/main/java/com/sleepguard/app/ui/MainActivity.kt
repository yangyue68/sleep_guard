package com.sleepguard.app.ui

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.sleepguard.app.R
import com.sleepguard.app.data.Prefs

class MainActivity : AppCompatActivity() {

    private val statusFragment = StatusFragment()
    private val guardFragment = GuardFragment()
    private val statsFragment = StatsFragment()
    private val settingsFragment = SettingsFragment()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val nav = findViewById<BottomNavigationView>(R.id.bottomNav)
        nav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_status -> switchTo(statusFragment)
                R.id.nav_guard -> switchTo(guardFragment)
                R.id.nav_stats -> switchTo(statsFragment)
                R.id.nav_settings -> switchTo(settingsFragment)
            }
            true
        }
        if (savedInstanceState == null) {
            nav.selectedItemId = R.id.nav_status
        }
    }

    override fun onResume() {
        super.onResume()
        if (!Prefs(this).onboardingDone) {
            startActivity(Intent(this, OnboardingActivity::class.java))
        }
    }

    private fun switchTo(f: Fragment) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.container, f)
            .commitAllowingStateLoss()
    }
}