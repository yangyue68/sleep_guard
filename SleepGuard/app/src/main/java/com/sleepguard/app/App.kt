package com.sleepguard.app

import android.app.Application
import com.sleepguard.app.data.Prefs
import com.sleepguard.app.service.GuardService

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        // 完成引导后，应用启动时确保守护服务运行
        if (Prefs(this).onboardingDone) {
            GuardService.start(this)
        }
    }
}