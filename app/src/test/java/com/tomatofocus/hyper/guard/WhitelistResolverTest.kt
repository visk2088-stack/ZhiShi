package com.tomatofocus.hyper.guard

import android.content.Context
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WhitelistResolverTest {
    private val context = mockk<Context>(relaxed = true) {
        every { packageName } returns "com.tomatofocus.hyper"
        every { getSystemService(any<String>()) } returns null
    }
    private val resolver = WhitelistResolver(context, mockk(relaxed = true))

    @Test
    fun allowsSystemDialerAndImeAlways() {
        val emptyWhitelist = emptySet<String>()
        assertTrue(resolver.isAllowed("com.android.contacts", null, emptyWhitelist, strict = true))
        assertTrue(resolver.isAllowed("com.android.incallui", null, emptyWhitelist, strict = true))
        assertTrue(resolver.isAllowed("com.miui.securityinputmethod", null, emptyWhitelist, strict = true))
        assertTrue(resolver.isAllowed("com.miui.home", null, emptyWhitelist, strict = true))
    }

    @Test
    fun blocksDisallowedAndHandlesSystemManagementByMode() {
        val whitelist = setOf("com.study.baicizhan")
        assertTrue(resolver.isAllowed("com.study.baicizhan", null, whitelist, strict = true))
        assertFalse(resolver.isAllowed("com.tencent.mm", null, whitelist, strict = false))

        // Normal mode allows HyperOS Security Center & Settings dialogs without false positives
        assertTrue(resolver.isAllowed("com.android.settings", null, whitelist, strict = false))
        assertTrue(resolver.isAllowed("com.miui.securitycenter", null, whitelist, strict = false))
        assertTrue(resolver.isAllowed("com.miui.securitycenter", "com.miui.powercenter.legacypowerrank.PowerDetailActivity", whitelist, strict = false))

        // Strict mode still blocks main Settings / Security Center / App Details screens
        assertFalse(resolver.isAllowed("com.android.settings", null, whitelist, strict = true))
        assertFalse(resolver.isAllowed("com.miui.securitycenter", null, whitelist, strict = true))
        assertFalse(resolver.isAllowed("com.miui.securitycenter", "com.miui.appmanager.ApplicationsDetailsActivity", whitelist, strict = true))
    }

    @Test
    fun allowsTransientHyperOsSecurityPromptsEvenInStrictMode() {
        val empty = emptySet<String>()
        assertTrue(resolver.isAllowed("com.miui.securitycenter", "com.miui.applicationlock.AppLockActivity", empty, strict = true))
        assertTrue(resolver.isAllowed("com.miui.securitycenter", "com.miui.wakepath.ui.ConfirmStartActivity", empty, strict = true))
        assertTrue(resolver.isAllowed("com.android.settings", "com.android.settings.connecteddevice.usb.UsbPreferenceActivity", empty, strict = true))

        listOf(
            "com.miui.securitycore",
            "com.miui.guardprovider",
            "com.lbe.security.miui",
            "com.miui.touchassistant",
            "com.samsung.android.app.cocktailbarservice",
            "com.samsung.android.applock",
            "com.oplus.smartsidebar",
            "com.vivo.floatingball",
            "com.hihonor.HnDock",
        ).forEach { pkg ->
            assertTrue("$pkg should be allowed in strict mode", resolver.isAllowed(pkg, null, empty, strict = true))
            assertTrue("$pkg should be transient", resolver.isTransientPackage(pkg))
        }

        // Multi-OEM AppLock & Home launcher helpers
        assertTrue(resolver.isAllowed("com.oplus.safecenter", "com.oplus.safecenter.AppLockActivity", empty, strict = true))
        assertTrue(resolver.isAllowed("com.vivo.permissionmanager", "com.vivo.permissionmanager.BiometricActivity", empty, strict = true))
        assertTrue(resolver.isHomeLauncherPackage("com.miui.home"))
        assertTrue(resolver.isHomeLauncherPackage("com.sec.android.app.launcher"))
        assertTrue(resolver.isHomeLauncherPackage("com.oppo.launcher"))
        assertTrue(resolver.isHomeLauncherPackage("com.bbk.launcher2"))
        assertTrue(resolver.isHomeLauncherPackage("com.google.android.apps.nexuslauncher"))
    }

    @Test
    fun allowsDeskClockAlarmRingingScreen() {
        assertTrue(
            resolver.isAllowed(
                "com.android.deskclock",
                "com.android.deskclock.alarm.AlarmAlertFullScreenActivity",
                emptySet(),
                strict = true
            )
        )
        assertFalse(
            resolver.isAllowed(
                "com.android.deskclock",
                "com.android.deskclock.DeskClockTabActivity",
                emptySet(),
                strict = true
            )
        )
    }
}
