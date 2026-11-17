package com.duban.app.data

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("duban_prefs", Context.MODE_PRIVATE)

    var boardEnabled: Boolean
        get() = sp.getBoolean("board_enabled", true)
        set(value) = sp.edit().putBoolean("board_enabled", value).apply()

    var honorStartupConfirmed: Boolean
        get() = sp.getBoolean("honor_startup_confirmed", false)
        set(value) = sp.edit().putBoolean("honor_startup_confirmed", value).apply()

    var lockNotifConfirmed: Boolean
        get() = sp.getBoolean("lock_notif_confirmed", false)
        set(value) = sp.edit().putBoolean("lock_notif_confirmed", value).apply()

    var wechatCaptureEnabled: Boolean
        get() = sp.getBoolean("wechat_capture_enabled", true)
        set(value) = sp.edit().putBoolean("wechat_capture_enabled", value).apply()

    var onboardingDone: Boolean
        get() = sp.getBoolean("onboarding_done", false)
        set(value) = sp.edit().putBoolean("onboarding_done", value).apply()
}
