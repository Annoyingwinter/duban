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

    /** Package names whose notifications are read. WeChat only until the user picks more. */
    var captureApps: Set<String>
        get() = sp.getStringSet("capture_apps", null)?.toSet() ?: setOf("com.tencent.mm")
        set(value) = sp.edit().putStringSet("capture_apps", HashSet(value)).apply()

    /** Off by default: every conversation of a ticked app is read. On: only ticked conversations. */
    var whitelistOnly: Boolean
        get() = sp.getBoolean("whitelist_only", false)
        set(value) = sp.edit().putBoolean("whitelist_only", value).apply()

    /** Where the floating suggestion card sits: "right", "left" (bottom corners) or "top". */
    var overlayPosition: String
        get() = sp.getString("overlay_position", "right") ?: "right"
        set(value) = sp.edit().putString("overlay_position", value).apply()

    var popupConfirmed: Boolean
        get() = sp.getBoolean("popup_confirmed", false)
        set(value) = sp.edit().putBoolean("popup_confirmed", value).apply()

    var onboardingDone: Boolean
        get() = sp.getBoolean("onboarding_done", false)
        set(value) = sp.edit().putBoolean("onboarding_done", value).apply()
}
