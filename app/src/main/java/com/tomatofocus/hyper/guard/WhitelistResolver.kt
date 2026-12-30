package com.tomatofocus.hyper.guard

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager
import com.tomatofocus.hyper.core.data.db.WhitelistDao
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WhitelistResolver @Inject constructor(
    @ApplicationContext private val context: Context,
    private val whitelistDao: WhitelistDao,
) {
    /**
     * Multi-OEM always-allowed system packages (Xiaomi HyperOS/MIUI, OPPO/OnePlus/Realme,
     * vivo/iQOO, Honor, Huawei, Samsung, Pixel / AOSP).
     * Active home launchers, dialers, and IMEs are ALSO resolved dynamically at runtime.
     */
    val staticHomeLaunchers: Set<String> = setOf(
        "com.miui.home",
        "com.oppo.launcher",
        "com.android.launcher",
        "com.android.launcher3",
        "com.oneplus.launcher",
        "com.bbk.launcher2",
        "com.vivo.launcher",
        "com.hihonor.android.launcher",
        "com.huawei.android.launcher",
        "com.sec.android.app.launcher",
        "com.meizu.flyme.launcher",
        "com.motorola.launcher3",
        "com.nothing.launcher",
        "com.google.android.apps.nexuslauncher",
        "cn.nubia.launcher",
        "com.asus.launcher",
    )

    val staticSystemAllowed: Set<String> = setOf(
        // Self & Android framework
        context.packageName,
        "android",
        // SystemUI & Permission dialogs
        "com.miui.home",
        "com.android.systemui",
        "miui.systemui.plugin",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.intentresolver",
        "com.miui.screenshot",
        "com.android.systemui.accessibility.accessibilitymenu",
        "com.android.nfc",
        "com.google.android.nfc",
        "com.miui.tsmclient",
        "com.android.bips",
        "com.android.printspooler",
        // HyperOS 4 background security, permission, credential & system overlay services
        "com.miui.securitycore",
        "com.miui.securityadd",
        "com.miui.guardprovider",
        "com.lbe.security.miui",
        "com.xiaomi.trustservice",
        "com.android.credentialmanager",
        "com.android.keychain",
        "com.miui.contentcatcher",
        "com.miui.catcherpatch",
        "com.miui.touchassistant",
        "com.miui.freeform",
        "com.miui.wmsvc",
        "com.miui.notification",
        "com.miui.aod",
        "com.miui.misound",
        "com.xiaomi.mirror",
        "com.xiaomi.barrage",
        "com.xiaomi.aicr",
        "com.xiaomi.aiasst.service",
        "com.xiaomi.aiasst.vision",
        "com.xiaomi.xmsf",
        "com.xiaomi.account",
        "com.xiaomi.joyose",
        "com.xiaomi.finddevice",
        "com.android.mtp",
        // Samsung One UI
        "com.samsung.android.lool",
        "com.samsung.android.app.cocktailbarservice",
        "com.samsung.android.biometrics.app.setting",
        "com.samsung.android.honeyboard",
        "com.samsung.android.app.smartcapture",
        "com.samsung.android.applock",
        // ColorOS / Realme / OnePlus
        "com.oplus.securitypermission",
        "com.coloros.securitypermission",
        "com.coloros.smartsidebar",
        "com.oplus.smartsidebar",
        "com.oplus.screenshot",
        "com.coloros.screenshot",
        "com.oplus.uxdesign",
        "com.oplus.gesture",
        "com.oplus.exsystemservice",
        "com.oplus.notificationmanager",
        "com.oplus.battery",
        // OriginOS / vivo / iQOO
        "com.vivo.secime.service",
        "com.vivo.smartshot",
        "com.vivo.upslide",
        "com.vivo.floatingball",
        "com.vivo.smartmultiwindow",
        "com.vivo.fingerprintui",
        "com.vivo.abe",
        // MagicOS / Honor & Huawei
        "com.hihonor.securityserver",
        "com.huawei.securityserver",
        "com.hihonor.HnDock",
        "com.huawei.hwdockbar",
        "com.hihonor.screenshot",
        "com.hihonor.baidu.input",
        "com.hihonor.biometric",
        // Calls / Telecom (multi-OEM)
        "com.android.contacts",
        "com.android.dialer",
        "com.google.android.dialer",
        "com.android.incallui",
        "com.android.server.telecom",
        "com.android.server.telecomui",
        "com.android.phone",
        "com.xiaomi.phone",
        "com.qti.phone",
        "com.qualcomm.qti.confdialer",
        "com.android.stk",
        "com.samsung.android.incallui",
        "com.samsung.android.dialer",
        "com.huawei.contacts",
        "com.hihonor.contacts",
        "com.coloros.incallui",
        "com.oplus.incallui",
        "com.vivo.dialer",
        // HyperOS & common secure IMEs
        "com.miui.securityinputmethod",
        "com.xiaomi.type",
        "com.sohu.inputmethod.sogou.xiaomi",
        "com.iflytek.inputmethod.miui",
        "com.baidu.input_huawei",
        "com.google.android.inputmethod.latin",
    )

    private val clockPackages: Set<String> = setOf(
        "com.android.deskclock",
        "com.google.android.deskclock",
        "com.sec.android.app.clockpackage",
        "com.coloros.alarmclock",
        "com.oplus.alarmclock",
        "com.android.BBKClock",
        "com.hihonor.deskclock",
        "com.huawei.deskclock",
    )

    val transientSystemPackages: Set<String> = setOf(
        "android",
        "com.android.systemui",
        "miui.systemui.plugin",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.intentresolver",
        "com.miui.securityinputmethod",
        "com.miui.screenshot",
        "com.android.systemui.accessibility.accessibilitymenu",
        "com.android.nfc",
        "com.google.android.nfc",
        "com.miui.tsmclient",
        "com.android.bips",
        "com.android.printspooler",
        // Multi-OEM background security / overlay / management (never record as focus app usage)
        "com.miui.securitycenter",
        "com.miui.powerkeeper",
        "com.xiaomi.misettings",
        "com.meizu.safe",
        "cn.nubia.security2",
        "com.miui.securitycore",
        "com.miui.securityadd",
        "com.miui.guardprovider",
        "com.lbe.security.miui",
        "com.xiaomi.trustservice",
        "com.android.credentialmanager",
        "com.android.keychain",
        "com.miui.contentcatcher",
        "com.miui.catcherpatch",
        "com.miui.touchassistant",
        "com.miui.freeform",
        "com.miui.wmsvc",
        "com.miui.notification",
        "com.miui.aod",
        "com.miui.misound",
        "com.xiaomi.mirror",
        "com.xiaomi.barrage",
        "com.xiaomi.aicr",
        "com.xiaomi.aiasst.service",
        "com.xiaomi.aiasst.vision",
        "com.xiaomi.xmsf",
        "com.xiaomi.account",
        "com.xiaomi.joyose",
        "com.xiaomi.finddevice",
        "com.android.mtp",
        // Samsung One UI
        "com.samsung.android.lool",
        "com.samsung.android.app.cocktailbarservice",
        "com.samsung.android.biometrics.app.setting",
        "com.samsung.android.honeyboard",
        "com.samsung.android.app.smartcapture",
        "com.samsung.android.applock",
        // ColorOS / Realme / OnePlus
        "com.oplus.securitypermission",
        "com.coloros.securitypermission",
        "com.coloros.smartsidebar",
        "com.oplus.smartsidebar",
        "com.oplus.screenshot",
        "com.coloros.screenshot",
        "com.oplus.uxdesign",
        "com.oplus.gesture",
        "com.oplus.exsystemservice",
        "com.oplus.notificationmanager",
        "com.oplus.battery",
        // OriginOS / vivo / iQOO
        "com.vivo.secime.service",
        "com.vivo.smartshot",
        "com.vivo.upslide",
        "com.vivo.floatingball",
        "com.vivo.smartmultiwindow",
        "com.vivo.fingerprintui",
        "com.vivo.abe",
        // MagicOS / Honor & Huawei
        "com.hihonor.securityserver",
        "com.huawei.securityserver",
        "com.hihonor.HnDock",
        "com.huawei.hwdockbar",
        "com.hihonor.screenshot",
        "com.hihonor.baidu.input",
        "com.hihonor.biometric",
    )

    /**
     * System management apps that are allowed in normal focus mode, and only blocked
     * on non-dialog main/details screens during Strict Mode.
     */
    val systemManagementPackages: Set<String> = setOf(
        "com.android.settings",
        "com.miui.securitycenter",
        "com.miui.powerkeeper",
        "com.xiaomi.misettings",
        "com.coloros.safecenter",
        "com.oplus.safecenter",
        "com.iqoo.secure",
        "com.vivo.permissionmanager",
        "com.huawei.systemmanager",
        "com.hihonor.systemmanager",
        "com.meizu.safe",
        "cn.nubia.security2",
    )

    /**
     * Packages whose historical false-positive usage/block records should be cleaned up.
     */
    val securityFalsePositiveCleanupPackages: Set<String> = setOf(
        "com.miui.securitycenter",
        "com.miui.securitycore",
        "com.miui.securityadd",
        "com.miui.guardprovider",
        "com.lbe.security.miui",
        "com.miui.powerkeeper",
        "com.miui.touchassistant",
        "com.miui.contentcatcher",
        "com.miui.misound",
        "com.xiaomi.trustservice",
    )

    /**
     * Sensitive system management & installer apps explicitly blocked during Strict Mode across OEMs.
     */
    val strictModeBlockedPackages: Set<String> = systemManagementPackages + setOf(
        "com.miui.packageinstaller",
        "com.android.packageinstaller",
    )

    fun isSystemManagementPackage(packageName: String): Boolean = packageName in systemManagementPackages

    private fun isStrictAllowedSystemDialog(packageName: String, className: String?): Boolean {
        if (className.isNullOrBlank()) return false
        if (className.startsWith("android.widget.") ||
            className.startsWith("android.view.") ||
            className.startsWith("android.app.Dialog") ||
            className.startsWith("miuix.appcompat.app.AlertDialog")
        ) {
            return true
        }
        val lower = className.lowercase()
        return lower.contains("applock") ||
            lower.contains("applicationlock") ||
            lower.contains("confirmaccesscontrol") ||
            lower.contains("fingerprint") ||
            lower.contains("biometric") ||
            lower.contains("wakepath") ||
            lower.contains("confirmstart") ||
            lower.contains("specialpermissionintercept") ||
            lower.contains("permissionsdialog") ||
            lower.contains("permissionintercept") ||
            lower.contains("usbpreference") ||
            lower.contains("bluetoothpairing") ||
            lower.contains("wifidialog") ||
            lower.contains("sidebar") ||
            lower.contains("dock") ||
            lower.contains("videobox") ||
            lower.contains("gamebooster") ||
            lower.contains("gameturbo") ||
            lower.contains("quickreply")
    }

    private var cachedDynamicAllowed: Set<String> = emptySet()
    private var cachedHomePackages: Set<String> = emptySet()
    private var cachedImePackages: Set<String> = emptySet()
    private var lastDynamicRefreshMs: Long = 0L

    private var cachedProfileId: Long? = null
    private var cachedProfileApps: Set<String> = emptySet()

    suspend fun loadProfileApps(profileId: Long?): Set<String> {
        if (profileId == null) return emptySet()
        val apps = whitelistDao.getApps(profileId).map { it.packageName }.toSet()
        cachedProfileId = profileId
        cachedProfileApps = apps
        return apps
    }

    fun updateCachedProfileApps(profileId: Long, packages: Set<String>) {
        cachedProfileId = profileId
        cachedProfileApps = packages
    }

    private fun refreshDynamicPackages() {
        val now = System.currentTimeMillis()
        if (now - lastDynamicRefreshMs < 30_000L && cachedDynamicAllowed.isNotEmpty()) {
            return
        }
        val imes = mutableSetOf<String>()
        val homes = mutableSetOf<String>()
        val dynamic = mutableSetOf<String>()
        runCatching {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.enabledInputMethodList.forEach { imes += it.packageName }
        }
        runCatching {
            val defaultIme = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.DEFAULT_INPUT_METHOD
            )
            defaultIme?.substringBefore("/")?.takeIf { it.isNotBlank() }?.let { imes += it }
        }
        dynamic += imes
        runCatching {
            val telecom = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            telecom.defaultDialerPackage?.let { dynamic += it }
        }
        runCatching {
            val pm = context.packageManager
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val resolvedHomes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(homeIntent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
            resolvedHomes.forEach { it.activityInfo?.packageName?.let { pkg -> homes += pkg; dynamic += pkg } }
        }
        runCatching {
            val pm = context.packageManager
            val dialIntent = Intent(Intent.ACTION_DIAL)
            val resolvedDialers = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(dialIntent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(dialIntent, 0)
            }
            resolvedDialers.forEach { it.activityInfo?.packageName?.let { pkg -> dynamic += pkg } }
        }
        cachedImePackages = imes
        cachedHomePackages = homes
        cachedDynamicAllowed = dynamic
        lastDynamicRefreshMs = now
    }

    fun isHomeLauncherPackage(packageName: String): Boolean {
        refreshDynamicPackages()
        return packageName in staticHomeLaunchers || packageName in cachedHomePackages
    }

    fun getDynamicImePackages(): Set<String> {
        refreshDynamicPackages()
        return cachedImePackages
    }

    fun isTransientPackage(packageName: String): Boolean {
        refreshDynamicPackages()
        return packageName in transientSystemPackages || packageName in cachedImePackages
    }

    fun isAlwaysAllowed(packageName: String): Boolean {
        refreshDynamicPackages()
        return packageName in staticSystemAllowed || packageName in cachedDynamicAllowed
    }

    fun isAllowed(
        packageName: String,
        className: String?,
        userWhitelist: Set<String>,
        strict: Boolean,
        isEmergencyBypass: Boolean = false,
    ): Boolean {
        if (packageName.isBlank()) return true
        if (isEmergencyBypass && packageName == context.packageName) return true
        // Allow alarm ringing screens across OEM clock apps unconditionally
        if (packageName in clockPackages && className != null) {
            val lower = className.lowercase()
            if (lower.contains("alarmalert") || lower.contains("alarmring") || (lower.contains("alarm") && !lower.contains("tab"))) {
                return true
            }
        }
        if (packageName in systemManagementPackages) {
            return if (!strict) true else isStrictAllowedSystemDialog(packageName, className)
        }
        if (strict && packageName in strictModeBlockedPackages) return false
        if (isAlwaysAllowed(packageName)) return true
        return packageName in userWhitelist
    }
}
