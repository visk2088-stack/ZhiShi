package com.tomatofocus.hyper.core.hyperos

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import com.tomatofocus.hyper.core.data.prefs.UserSettings
import com.tomatofocus.hyper.guard.GuardAccessibilityService

enum class OemFamily {
    HYPEROS_MIUI,
    COLOROS_OPLUS,
    ORIGINOS_VIVO,
    MAGICOS_HONOR,
    HARMONY_HUAWEI,
    ONEUI_SAMSUNG,
    FLYME_MEIZU,
    MYUI_MOTO,
    REDMAGIC_NUBIA,
    NOTHING_OS,
    GENERIC_ANDROID,
}

object RomDetector {
    fun getSystemProperty(key: String): String {
        return runCatching {
            val clazz = Class.forName("android.os.SystemProperties")
            val get = clazz.getMethod("get", String::class.java, String::class.java)
            get.invoke(null, key, "") as? String ?: ""
        }.getOrDefault("")
    }

    val oemFamily: OemFamily by lazy {
        val brand = Build.BRAND.lowercase()
        val mfr = Build.MANUFACTURER.lowercase()
        val display = Build.DISPLAY.lowercase()
        when {
            getSystemProperty("ro.mi.os.version.name").isNotBlank() ||
                getSystemProperty("ro.miui.ui.version.name").isNotBlank() ||
                brand in setOf("xiaomi", "redmi", "poco") -> OemFamily.HYPEROS_MIUI
            getSystemProperty("ro.build.version.opporom").isNotBlank() ||
                getSystemProperty("ro.oplus.version").isNotBlank() ||
                brand in setOf("oppo", "oneplus", "realme") ||
                mfr in setOf("oppo", "oneplus", "realme") -> OemFamily.COLOROS_OPLUS
            getSystemProperty("ro.vivo.os.build.display.id").isNotBlank() ||
                brand in setOf("vivo", "iqoo") ||
                mfr.contains("vivo") -> OemFamily.ORIGINOS_VIVO
            getSystemProperty("ro.magic.version").isNotBlank() ||
                brand.contains("honor") ||
                mfr.contains("honor") -> OemFamily.MAGICOS_HONOR
            brand.contains("huawei") || mfr.contains("huawei") -> OemFamily.HARMONY_HUAWEI
            getSystemProperty("ro.build.version.oneui").isNotBlank() ||
                brand.contains("samsung") ||
                mfr.contains("samsung") -> OemFamily.ONEUI_SAMSUNG
            display.contains("flyme") || brand == "meizu" || mfr.contains("meizu") -> OemFamily.FLYME_MEIZU
            brand in setOf("motorola", "moto", "lenovo") || mfr.contains("motorola") -> OemFamily.MYUI_MOTO
            brand in setOf("nubia", "redmagic") || mfr.contains("nubia") -> OemFamily.REDMAGIC_NUBIA
            brand == "nothing" || mfr.contains("nothing") -> OemFamily.NOTHING_OS
            else -> OemFamily.GENERIC_ANDROID
        }
    }

    val isHyperOs: Boolean
        get() = oemFamily == OemFamily.HYPEROS_MIUI

    val oemDisplayName: String by lazy {
        when (oemFamily) {
            OemFamily.HYPEROS_MIUI -> if (hyperOsVersionName.isNotBlank()) "澎湃 OS $hyperOsVersionName" else "MIUI / 澎湃 OS"
            OemFamily.COLOROS_OPLUS -> "ColorOS / Realme UI / OxygenOS"
            OemFamily.ORIGINOS_VIVO -> "OriginOS / FuntouchOS"
            OemFamily.MAGICOS_HONOR -> "MagicOS"
            OemFamily.HARMONY_HUAWEI -> "HarmonyOS / EMUI"
            OemFamily.ONEUI_SAMSUNG -> "Samsung One UI"
            OemFamily.FLYME_MEIZU -> "Flyme"
            OemFamily.MYUI_MOTO -> "MYUI / 拯救者"
            OemFamily.REDMAGIC_NUBIA -> "RedMagic OS / MyOS"
            OemFamily.NOTHING_OS -> "Nothing OS"
            OemFamily.GENERIC_ANDROID -> "原生 Android"
        }
    }

    val supportsAutoStartSetting: Boolean by lazy {
        oemFamily in setOf(
            OemFamily.HYPEROS_MIUI,
            OemFamily.COLOROS_OPLUS,
            OemFamily.ORIGINOS_VIVO,
            OemFamily.MAGICOS_HONOR,
            OemFamily.HARMONY_HUAWEI,
            OemFamily.FLYME_MEIZU,
            OemFamily.REDMAGIC_NUBIA,
        )
    }

    val supportsBgPopupSetting: Boolean by lazy {
        oemFamily in setOf(
            OemFamily.HYPEROS_MIUI,
            OemFamily.ORIGINOS_VIVO,
            OemFamily.FLYME_MEIZU,
        )
    }

    val batteryGuideSummary: String by lazy {
        when (oemFamily) {
            OemFamily.HYPEROS_MIUI -> "进入「电量消耗 / 省电策略」选择「无限制」"
            OemFamily.COLOROS_OPLUS -> "进入「耗电管理」开启「允许后台活动」与「允许完全后台行为」"
            OemFamily.ORIGINOS_VIVO -> "进入「电池 → 后台高耗电」允许知时后台运行"
            OemFamily.MAGICOS_HONOR, OemFamily.HARMONY_HUAWEI -> "进入「应用启动管理」改为手动并开启允许后台活动"
            OemFamily.ONEUI_SAMSUNG -> "进入「电池」设置为「不受限制」"
            OemFamily.FLYME_MEIZU -> "进入「电量管理」允许知时后台运行"
            OemFamily.REDMAGIC_NUBIA -> "进入「电池 → 应用后台管理」设置为不限制"
            else -> "进入「应用信息 → 电池」设置为「不受限制 / 无限制」"
        }
    }

    val hyperOsVersionName: String by lazy {
        getSystemProperty("ro.mi.os.version.name").ifBlank {
            getSystemProperty("ro.miui.ui.version.name")
        }
    }

    val hyperOsIncremental: String by lazy {
        getSystemProperty("ro.mi.os.version.incremental")
    }

    val deviceDisplaySummary: String by lazy {
        val model = Build.MODEL
        when (oemFamily) {
            OemFamily.HYPEROS_MIUI -> {
                val ver = hyperOsVersionName.ifBlank { "MIUI" }
                val inc = hyperOsIncremental.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                "$model · HyperOS $ver$inc"
            }
            OemFamily.HARMONY_HUAWEI -> "$model · $oemDisplayName"
            else -> "$model · $oemDisplayName / Android ${Build.VERSION.RELEASE}"
        }
    }

    val effectiveSdkInt: Int by lazy {
        val raw = Build.VERSION.SDK_INT
        if (raw >= 24) raw else getSystemProperty("ro.system.build.version.sdk").toIntOrNull() ?: raw
    }

    fun readFocusProtocol(context: Context): Int = runCatching {
        Settings.System.getInt(context.contentResolver, "notification_focus_protocol", 0)
    }.getOrDefault(0)
}

object MiuiAppOps {
    const val OP_BACKGROUND_START_ACTIVITY = 10021
    const val OP_SHOW_WHEN_LOCKED = 10020

    @SuppressLint("DiscouragedPrivateApi")
    fun checkOp(context: Context, op: Int): Boolean? {
        if (!RomDetector.isHyperOs) return null
        return runCatching {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val method = AppOpsManager::class.java.getMethod(
                "checkOpNoThrow",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                String::class.java
            )
            val result = method.invoke(appOps, op, Process.myUid(), context.packageName) as Int
            result == AppOpsManager.MODE_ALLOWED
        }.getOrNull()
    }
}

object HyperOsIntents {
    private fun startFirstAvailable(context: Context, candidates: List<Intent>) {
        val flags = Intent.FLAG_ACTIVITY_NEW_TASK
        for (intent in candidates) {
            val launched = runCatching {
                context.startActivity(intent.addFlags(flags))
                true
            }.getOrDefault(false)
            if (launched) return
        }
    }

    fun appDetailsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }

    fun openAppDetails(context: Context) {
        startFirstAvailable(context, listOf(appDetailsIntent(context)))
    }

    fun openNotificationSettings(context: Context) {
        startFirstAvailable(
            context,
            listOf(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                },
                appDetailsIntent(context),
            ),
        )
    }

    fun openUsageAccessSettings(context: Context) {
        startFirstAvailable(
            context,
            listOf(
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                },
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
                appDetailsIntent(context),
            ),
        )
    }

    fun openAccessibilitySettings(context: Context) {
        startFirstAvailable(context, listOf(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), appDetailsIntent(context)))
    }

    fun openExactAlarmSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            startFirstAvailable(
                context,
                listOf(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                        data = Uri.fromParts("package", context.packageName, null)
                    },
                    appDetailsIntent(context),
                ),
            )
        } else {
            openAppDetails(context)
        }
    }

    @SuppressLint("BatteryLife")
    fun openIgnoreBatteryOptimization(context: Context) {
        startFirstAvailable(
            context,
            listOf(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                },
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                appDetailsIntent(context),
            ),
        )
    }

    fun openDndPolicySettings(context: Context) {
        startFirstAvailable(context, listOf(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS), appDetailsIntent(context)))
    }

    /**
     * Multi-OEM AutoStart settings deep links (Xiaomi, OPPO/OnePlus/Realme, vivo/iQOO, Honor, Huawei, Samsung fallback).
     */
    fun openAutoStartSettings(context: Context) {
        val candidates = when (RomDetector.oemFamily) {
            OemFamily.HYPEROS_MIUI -> listOf(
                Intent("miui.intent.action.OP_AUTO_START").addCategory(Intent.CATEGORY_DEFAULT),
                Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
            )
            OemFamily.COLOROS_OPLUS -> listOf(
                Intent().setComponent(ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity")),
                Intent().setComponent(ComponentName("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity")),
                Intent().setComponent(ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity")),
            )
            OemFamily.ORIGINOS_VIVO -> listOf(
                Intent().setComponent(ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity")),
                Intent().setComponent(ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity")),
            )
            OemFamily.MAGICOS_HONOR -> listOf(
                Intent().setComponent(ComponentName("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity")),
            )
            OemFamily.HARMONY_HUAWEI -> listOf(
                Intent().setComponent(ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity")),
                Intent().setComponent(ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity")),
            )
            OemFamily.FLYME_MEIZU -> listOf(
                Intent("com.meizu.safe.security.SHOW_APPSEC").putExtra("packageName", context.packageName),
                Intent().setComponent(ComponentName("com.meizu.safe", "com.meizu.safe.permission.SmartBGActivity")),
            )
            OemFamily.REDMAGIC_NUBIA -> listOf(
                Intent().setComponent(ComponentName("cn.nubia.security2", "cn.nubia.security.permission.PowerSavingActivity")),
            )
            else -> emptyList()
        }
        startFirstAvailable(context, candidates + appDetailsIntent(context))
    }

    fun openHyperBatterySettings(context: Context) {
        val candidates = when (RomDetector.oemFamily) {
            OemFamily.HYPEROS_MIUI -> listOf(
                Intent().apply {
                    component = ComponentName("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity")
                    putExtra("package_name", context.packageName)
                    putExtra("package_label", "知时")
                },
            )
            OemFamily.COLOROS_OPLUS -> listOf(
                Intent().setComponent(ComponentName("com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity")),
                Intent().setComponent(ComponentName("com.coloros.oppoguardelf", "com.coloros.powermanager.fuelgaue.PowerUsageModelActivity")),
            )
            OemFamily.ORIGINOS_VIVO -> listOf(
                Intent().setComponent(ComponentName("com.vivo.abe", "com.vivo.applicationbehaviorengine.ui.ExcessivePowerManagerActivity")),
                Intent().setComponent(ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager")),
            )
            OemFamily.MAGICOS_HONOR -> listOf(
                Intent().setComponent(ComponentName("com.hihonor.systemmanager", "com.hihonor.systemmanager.power.ui.HwPowerManagerActivity")),
            )
            OemFamily.FLYME_MEIZU -> listOf(
                Intent().setComponent(ComponentName("com.meizu.safe", "com.meizu.safe.powerui.PowerAppPermissionActivity")),
            )
            OemFamily.REDMAGIC_NUBIA -> listOf(
                Intent().setComponent(ComponentName("cn.nubia.security2", "cn.nubia.security.permission.PowerSavingActivity")),
            )
            else -> emptyList()
        }
        startFirstAvailable(
            context,
            candidates + listOf(
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                appDetailsIntent(context),
            )
        )
    }

    fun openPermissionsEditor(context: Context) {
        val candidates = when (RomDetector.oemFamily) {
            OemFamily.HYPEROS_MIUI -> listOf(
                Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                    setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
                    putExtra("extra_pkgname", context.packageName)
                },
            )
            OemFamily.ORIGINOS_VIVO -> listOf(
                Intent().setComponent(ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.SoftPermissionDetailActivity"))
                    .putExtra("packagename", context.packageName),
            )
            OemFamily.FLYME_MEIZU -> listOf(
                Intent("com.meizu.safe.security.SHOW_APPSEC").putExtra("packageName", context.packageName),
            )
            else -> emptyList()
        }
        startFirstAvailable(context, candidates + appDetailsIntent(context))
    }
}

data class PermissionStatusSnapshot(
    val notificationsGranted: Boolean,
    val usageStatsGranted: Boolean,
    val accessibilityEnabled: Boolean,
    val accessibilityOnline: Boolean,
    val exactAlarmGranted: Boolean,
    val ignoringBatteryOpt: Boolean,
    val dndPolicyGranted: Boolean,
    val bgPopupGranted: Boolean?,
    val lockscreenDisplayGranted: Boolean?,
    val autoStartConfirmed: Boolean,
    val batteryUnrestrictedConfirmed: Boolean,
    val recentsLockedConfirmed: Boolean,
    val restrictedSettingsConfirmed: Boolean,
) {
    val allRequiredGranted: Boolean
        get() = notificationsGranted && usageStatsGranted && accessibilityEnabled && exactAlarmGranted

    val missingRequiredCount: Int
        get() = listOf(notificationsGranted, usageStatsGranted, accessibilityEnabled, exactAlarmGranted)
            .count { !it }
}

object PermissionChecker {
    fun check(context: Context, settings: UserSettings): PermissionStatusSnapshot {
        val notifications = NotificationManagerCompat.from(context).areNotificationsEnabled()

        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val usageMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        val usageGranted = usageMode == AppOpsManager.MODE_ALLOWED

        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        val expectedComponent = "${context.packageName}/${GuardAccessibilityService::class.java.name}"
        val shortComponent = "${context.packageName}/.guard.GuardAccessibilityService"
        val a11yEnabled = enabledServices.contains(expectedComponent, ignoreCase = true) ||
            enabledServices.contains(shortComponent, ignoreCase = true)

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val exactAlarm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else true

        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val ignoreBattery = powerManager.isIgnoringBatteryOptimizations(context.packageName)

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val dndGranted = nm.isNotificationPolicyAccessGranted

        val bgPopup = MiuiAppOps.checkOp(context, MiuiAppOps.OP_BACKGROUND_START_ACTIVITY)
        val lockscreen = MiuiAppOps.checkOp(context, MiuiAppOps.OP_SHOW_WHEN_LOCKED)

        return PermissionStatusSnapshot(
            notificationsGranted = notifications,
            usageStatsGranted = usageGranted,
            accessibilityEnabled = a11yEnabled,
            accessibilityOnline = GuardAccessibilityService.isOnline.value,
            exactAlarmGranted = exactAlarm,
            ignoringBatteryOpt = ignoreBattery,
            dndPolicyGranted = dndGranted,
            bgPopupGranted = bgPopup,
            lockscreenDisplayGranted = lockscreen,
            autoStartConfirmed = settings.autoStartConfirmed,
            batteryUnrestrictedConfirmed = settings.batteryUnrestrictedConfirmed,
            recentsLockedConfirmed = settings.recentsLockedConfirmed,
            restrictedSettingsConfirmed = settings.restrictedSettingsConfirmed,
        )
    }
}
