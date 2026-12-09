package com.esurfing.dialer.core.rom

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings

enum class RomFamily(
    val displayName: String,
    val shortName: String,
) {
    HYPER_OS("小米 HyperOS", "澎湃 OS"),
    MIUI("小米 MIUI", "MIUI"),
    COLOR_OS("OPPO / 一加 / 真我 ColorOS", "ColorOS"),
    ORIGIN_OS("vivo / iQOO OriginOS", "OriginOS"),
    HARMONY_OS("华为 HarmonyOS / EMUI", "鸿蒙 / EMUI"),
    MAGIC_OS("荣耀 MagicOS", "MagicOS"),
    FLYME("魅族 Flyme", "Flyme"),
    GENERIC("Android 原生 / 其他定制系统", "系统"),
}

data class RomProfile(
    val family: RomFamily,
    val versionLabel: String,
    val guideSteps: List<String>,
) {
    val fullTitle: String
        get() = if (versionLabel.isNotBlank()) "${family.displayName} ($versionLabel)" else family.displayName
}

object RomKeepAliveHelper {

    fun detectRom(): RomProfile {
        val manufacturer = Build.MANUFACTURER.orEmpty().lowercase()
        val brand = Build.BRAND.orEmpty().lowercase()
        val display = Build.DISPLAY.orEmpty()

        val hyperVer = getSystemProperty("ro.mi.os.version.name")
        val miuiVer = getSystemProperty("ro.miui.ui.version.name")
        val oplusVer = getSystemProperty("ro.build.version.oplusrom")
            .ifBlank { getSystemProperty("ro.build.version.opporom") }
        val vivoVer = getSystemProperty("ro.vivo.os.version")
            .ifBlank { getSystemProperty("ro.vivo.os.build.display.id") }
        val harmonyVer = getSystemProperty("hw_sc.build.platform.version")
        val emuiVer = getSystemProperty("ro.build.version.emui")
        val magicVer = getSystemProperty("ro.build.version.magic")

        return when {
            hyperVer.isNotBlank() -> RomProfile(
                family = RomFamily.HYPER_OS,
                versionLabel = hyperVer,
                guideSteps = listOf(
                    "1. 点击下方「自启动管理」，开启本应用自启动权限",
                    "2. 点击「省电策略」，选择「无限制」（避免息屏冻结心跳）",
                    "3. 多任务最近应用界面长按本应用卡片，点击锁头「锁定后台」",
                    "4. 应用详情中关闭「暂停未使用的应用活动」",
                ),
            )

            miuiVer.isNotBlank() || manufacturer.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco") -> RomProfile(
                family = RomFamily.MIUI,
                versionLabel = miuiVer,
                guideSteps = listOf(
                    "1. 开启「自启动管理」中的本应用开关",
                    "2. 将「省电策略」设为「无限制」",
                    "3. 在最近任务界面长按卡片并锁定后台",
                ),
            )

            oplusVer.isNotBlank() || manufacturer.contains("oppo") || manufacturer.contains("oneplus") || brand.contains("realme") -> RomProfile(
                family = RomFamily.COLOR_OS,
                versionLabel = oplusVer,
                guideSteps = listOf(
                    "1. 电池 → 应用耗电管理 → 开启「允许完全后台行为」与「允许应用自启动」",
                    "2. 最近任务界面点击本应用右上角「⋮」→ 选择「锁定」",
                    "3. 若开启了「睡眠待机优化」，建议关闭或将本应用加入白名单",
                ),
            )

            vivoVer.isNotBlank() || manufacturer.contains("vivo") || brand.contains("iqoo") -> RomProfile(
                family = RomFamily.ORIGIN_OS,
                versionLabel = vivoVer,
                guideSteps = listOf(
                    "1. 电池 → 后台耗电管理 → 将本应用设为「允许后台高耗电」",
                    "2. i 管家 → 应用管理 → 权限管理 → 开启「自启动」与「关联启动」",
                    "3. 最近任务界面下拉本应用卡片，点击「锁定」防止一键清理",
                ),
            )

            magicVer.isNotBlank() || manufacturer.contains("honor") || brand.contains("honor") -> RomProfile(
                family = RomFamily.MAGIC_OS,
                versionLabel = magicVer,
                guideSteps = listOf(
                    "1. 电池 → 应用启动管理 → 关闭本应用「自动管理」",
                    "2. 在弹窗中同时勾选「允许自启动」「允许后台活动」",
                    "3. 最近任务界面下滑本应用卡片加锁",
                ),
            )

            harmonyVer.isNotBlank() || emuiVer.isNotBlank() || manufacturer.contains("huawei") -> RomProfile(
                family = RomFamily.HARMONY_OS,
                versionLabel = harmonyVer.ifBlank { emuiVer },
                guideSteps = listOf(
                    "1. 设置 → 应用和服务 → 应用启动管理 → 关闭本应用「自动管理」",
                    "2. 在手动管理中勾选「允许自启动」「允许后台活动」",
                    "3. 最近任务界面下拉本应用卡片锁定后台",
                ),
            )

            display.contains("flyme", ignoreCase = true) || manufacturer.contains("meizu") -> RomProfile(
                family = RomFamily.FLYME,
                versionLabel = display.take(24),
                guideSteps = listOf(
                    "1. 手机管家 → 权限管理 → 后台管理 → 选择「允许后台运行」",
                    "2. 电池设置中关闭本应用的后台冻结策略",
                    "3. 最近任务界面锁定本应用卡片",
                ),
            )

            else -> RomProfile(
                family = RomFamily.GENERIC,
                versionLabel = "Android ${Build.VERSION.RELEASE}",
                guideSteps = listOf(
                    "1. 开启「忽略电池优化白名单」，防止 Doze 模式延迟心跳",
                    "2. 在系统应用详情 → 电池 中选择「不受限制」",
                    "3. 保持通知栏常驻权限开启，维持前台服务优先级",
                ),
            )
        }
    }

    fun openAutoStartSettings(context: Context): Boolean {
        val pkg = context.packageName
        val rom = detectRom().family
        val candidates = when (rom) {
            RomFamily.HYPER_OS, RomFamily.MIUI -> listOf(
                componentIntent("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
                componentIntent("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
                    .putExtra("extra_pkgname", pkg),
            )

            RomFamily.COLOR_OS -> listOf(
                componentIntent("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
                componentIntent("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
                componentIntent("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
                componentIntent("com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity"),
            )

            RomFamily.ORIGIN_OS -> listOf(
                componentIntent("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
                componentIntent("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
                componentIntent("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
            )

            RomFamily.HARMONY_OS -> listOf(
                componentIntent("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                componentIntent("com.huawei.systemmanager", "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity"),
                componentIntent("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
            )

            RomFamily.MAGIC_OS -> listOf(
                componentIntent("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                componentIntent("com.hihonor.systemmanager", "com.hihonor.systemmanager.appcontrol.activity.StartupAppControlActivity"),
                componentIntent("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            )

            RomFamily.FLYME -> listOf(
                Intent("com.meizu.safe.security.SHOW_APPSEC").apply {
                    setPackage("com.meizu.safe")
                    putExtra("packageName", pkg)
                },
            )

            RomFamily.GENERIC -> emptyList()
        }
        return launchFirstResolvable(context, candidates)
    }

    fun openBatterySaverSettings(context: Context): Boolean {
        val pkg = context.packageName
        val appLabel = runCatching {
            context.applicationInfo.loadLabel(context.packageManager).toString()
        }.getOrDefault("天翼校园认证")
        val rom = detectRom().family

        val candidates = when (rom) {
            RomFamily.HYPER_OS, RomFamily.MIUI -> listOf(
                componentIntent("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity").apply {
                    putExtra("package_name", pkg)
                    putExtra("package_label", appLabel)
                },
                componentIntent("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsContainerManagementActivity"),
            )

            RomFamily.COLOR_OS -> listOf(
                componentIntent("com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerControlActivity"),
                componentIntent("com.coloros.oppoguardelf", "com.coloros.powermanager.fuelgaue.PowerUsageModelActivity"),
                componentIntent("com.coloros.oppoguardelf", "com.coloros.powermanager.fuelgaue.PowerConsumptionActivity"),
            )

            RomFamily.ORIGIN_OS -> listOf(
                componentIntent("com.vivo.abe", "com.vivo.applicationbehaviorengine.ui.ExcessivePowerManagerActivity"),
                componentIntent("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
            )

            RomFamily.HARMONY_OS -> listOf(
                componentIntent("com.huawei.systemmanager", "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity"),
                componentIntent("com.huawei.systemmanager", "com.huawei.systemmanager.power.ui.HwPowerManagerActivity"),
            )

            RomFamily.MAGIC_OS -> listOf(
                componentIntent("com.hihonor.systemmanager", "com.hihonor.systemmanager.appcontrol.activity.StartupAppControlActivity"),
                componentIntent("com.hihonor.systemmanager", "com.hihonor.systemmanager.power.ui.HwPowerManagerActivity"),
            )

            RomFamily.FLYME -> listOf(
                componentIntent("com.meizu.safe", "com.meizu.safe.powerui.PowerAppPermissionActivity"),
            )

            RomFamily.GENERIC -> listOf(
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            )
        }
        return launchFirstResolvable(context, candidates)
    }

    fun buildAppDetailsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    private fun launchFirstResolvable(context: Context, intents: List<Intent>): Boolean {
        val pm = context.packageManager
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val resolved = runCatching {
                pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            }.getOrNull()
            if (resolved != null) {
                val started = runCatching {
                    context.startActivity(intent)
                    true
                }.getOrDefault(false)
                if (started) return true
            }
        }
        return runCatching {
            context.startActivity(buildAppDetailsIntent(context))
            true
        }.getOrDefault(false)
    }

    private fun componentIntent(pkg: String, cls: String): Intent =
        Intent().setComponent(ComponentName(pkg, cls))

    private fun getSystemProperty(key: String): String =
        runCatching {
            val clazz = Class.forName("android.os.SystemProperties")
            val method = clazz.getMethod("get", String::class.java, String::class.java)
            (method.invoke(null, key, "") as? String).orEmpty().trim()
        }.getOrDefault("")
}
