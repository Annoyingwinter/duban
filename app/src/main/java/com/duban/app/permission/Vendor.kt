package com.duban.app.permission

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build

/** Phone makers whose systems kill background apps or block background pop-ups in their own way. */
enum class Vendor(val label: String) {
    XIAOMI("小米/红米"),
    HUAWEI("华为"),
    HONOR("荣耀"),
    OPPO("OPPO/一加/真我"),
    VIVO("vivo/iQOO"),
    SAMSUNG("三星"),
    MEIZU("魅族"),
    OTHER("");

    companion object {
        fun current(): Vendor {
            val m = "${Build.MANUFACTURER} ${Build.BRAND}".lowercase()
            return when {
                "xiaomi" in m || "redmi" in m || "poco" in m -> XIAOMI
                "honor" in m -> HONOR
                "huawei" in m -> HUAWEI
                "oppo" in m || "oneplus" in m || "realme" in m -> OPPO
                "vivo" in m || "iqoo" in m -> VIVO
                "samsung" in m -> SAMSUNG
                "meizu" in m -> MEIZU
                else -> OTHER
            }
        }
    }
}

/**
 * Per-maker wording and settings pages for the two things stock Android does not cover:
 * letting the app start and stay in the background, and letting it show over the lock screen.
 * The settings pages are each maker's own and change between system versions, so every one is tried
 * in turn and the caller falls back to the app's details page.
 */
object VendorGuide {
    data class Step(val title: String, val why: String, val howTo: String)

    fun startup(v: Vendor): Step = when (v) {
        Vendor.XIAOMI -> Step(
            "小米：自启动和省电策略",
            "小米默认会在后台清掉督办，看板、提醒和采集都会停。",
            "手机管家 → 应用管理 → 权限 → 自启动管理，打开督办；再到 设置 → 应用设置 → 应用管理 → 督办 → 省电策略，选“无限制”。最后在最近任务里把督办卡片下拉上锁。",
        )
        Vendor.HUAWEI -> Step(
            "华为：应用启动管理",
            "华为默认自动管理后台，会关掉督办并且不让它自己再起来。",
            "设置 → 应用和服务 → 应用启动管理 → 督办：关闭自动管理，打开允许自启动、允许关联启动、允许后台活动。最近任务里把督办上锁。",
        )
        Vendor.HONOR -> Step(
            "荣耀：应用启动管理",
            "这是督办几小时后自己消失的最常见原因：荣耀默认自动管理后台，会把它关掉并且不让它自启。",
            "设置 → 应用 → 应用启动管理 → 督办：关闭自动管理，打开允许自启动、允许关联启动、允许后台活动。最近任务里把督办卡片下拉上锁。",
        )
        Vendor.OPPO -> Step(
            "OPPO/一加/真我：自启动和后台运行",
            "ColorOS 会限制后台应用，督办被关后看板和提醒都会停。",
            "设置 → 应用 → 应用管理 → 督办：打开“允许自启动”“允许关联启动”；耗电管理里打开“允许后台运行”。最近任务里锁定督办。",
        )
        Vendor.VIVO -> Step(
            "vivo/iQOO：自启动和后台耗电",
            "vivo 默认限制后台，督办被关后看板和提醒都会停。",
            "i管家 → 应用管理 → 权限管理 → 自启动，打开督办；设置 → 电池 → 后台耗电管理 → 督办，选“允许后台高耗电”。最近任务里锁定督办。",
        )
        Vendor.SAMSUNG -> Step(
            "三星：不让督办休眠",
            "三星会让一段时间没打开的应用进入休眠，督办随之停止。",
            "设置 → 电池 → 后台使用限制：确认督办不在“休眠应用”“深度休眠应用”里，并把它加入“永不休眠的应用”。",
        )
        Vendor.MEIZU -> Step(
            "魅族：后台管理",
            "Flyme 默认会清理后台应用。",
            "手机管家 → 权限管理 → 后台管理 → 督办，选“允许后台运行”；自启动管理里打开督办。",
        )
        Vendor.OTHER -> Step(
            "自启动和后台运行",
            "很多系统会在后台关掉不常用的应用，督办被关后看板和提醒都会停。",
            "在系统设置里找到督办的“自启动”“后台运行”“电池优化”相关选项，全部放开；最近任务里把督办上锁。",
        )
    }

    /** Makers that also gate pop-ups from the background and over the lock screen behind their own switches. */
    fun popup(v: Vendor): Step? = when (v) {
        Vendor.XIAOMI -> Step(
            "小米：后台弹出界面和锁屏显示",
            "小米单独管着这两项，不开的话锁屏看板和悬浮建议卡片都弹不出来。",
            "设置 → 应用设置 → 应用管理 → 督办 → 其他权限：打开“后台弹出界面”“锁屏显示”“显示悬浮窗”。",
        )
        Vendor.VIVO -> Step(
            "vivo：后台弹出界面和锁屏显示",
            "vivo 单独管着这两项，不开的话锁屏看板和悬浮建议卡片都弹不出来。",
            "i管家 → 应用管理 → 权限管理 → 督办：打开“后台弹出界面”“锁屏显示”“悬浮窗”。",
        )
        Vendor.OPPO -> Step(
            "OPPO：锁屏显示和悬浮窗",
            "部分 ColorOS 版本单独管锁屏上的显示，不开的话锁屏看板出不来。",
            "设置 → 应用 → 应用管理 → 督办 → 权限：打开“锁屏显示”“悬浮窗”（有“后台弹出界面”也一并打开）。",
        )
        else -> null
    }

    fun startupIntents(context: Context, v: Vendor): List<Intent> {
        val pkg = context.packageName
        fun component(p: String, c: String) = Intent().setComponent(ComponentName(p, c))
        return when (v) {
            Vendor.XIAOMI -> listOf(component("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"))
            Vendor.HUAWEI -> listOf(
                component("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                component("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
            )
            Vendor.HONOR -> listOf(
                component("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                component("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            )
            Vendor.OPPO -> listOf(
                component("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"),
                component("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
                component("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
            )
            Vendor.VIVO -> listOf(
                component("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
                component("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
            )
            Vendor.SAMSUNG -> listOf(component("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"))
            Vendor.MEIZU -> listOf(Intent("com.meizu.safe.security.SHOW_APPSEC").putExtra("packageName", pkg))
            Vendor.OTHER -> emptyList()
        }
    }

    fun popupIntents(context: Context, v: Vendor): List<Intent> {
        val pkg = context.packageName
        return when (v) {
            Vendor.XIAOMI -> listOf(
                Intent("miui.intent.action.APP_PERM_EDITOR")
                    .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
                    .putExtra("extra_pkgname", pkg),
                Intent("miui.intent.action.APP_PERM_EDITOR")
                    .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.AppPermissionsEditorActivity")
                    .putExtra("extra_pkgname", pkg),
            )
            Vendor.VIVO -> listOf(
                Intent().setClassName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.SoftPermissionDetailActivity")
                    .putExtra("packagename", pkg),
            )
            else -> emptyList()
        }
    }
}
