package com.iwip.qingci.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 外观与偏好枚举的 DataStore key 往返、未知值回退与默认值（方案 6.16 / 7.4）。 */
class AppearanceTest {

    @Test
    fun skinKeys_roundTripAndFallbackToDailan() {
        SkinId.entries.forEach { skin ->
            assertEquals(skin, SkinId.fromKey(skin.key))
        }
        assertEquals(SkinId.DAILAN, SkinId.fromKey(null))
        assertEquals(SkinId.DAILAN, SkinId.fromKey("unknown"))
        assertEquals(5, SkinId.entries.map { it.key }.toSet().size)
    }

    @Test
    fun themeModeKeys_roundTripAndFallbackToLight() {
        ThemeMode.entries.forEach { mode ->
            assertEquals(mode, ThemeMode.fromKey(mode.key))
        }
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromKey(null))
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromKey("auto"))
    }

    @Test
    fun weekStartKeys_roundTripAndFallbackToMonday() {
        assertEquals(WeekStart.MONDAY, WeekStart.fromKey("monday"))
        assertEquals(WeekStart.SUNDAY, WeekStart.fromKey("sunday"))
        assertEquals(WeekStart.MONDAY, WeekStart.fromKey(null))
        assertEquals(WeekStart.MONDAY, WeekStart.fromKey("friday"))
    }

    @Test
    fun appSettingsDefaults_matchDesignDecisions() {
        val defaults = AppSettings()
        assertEquals(SkinId.DAILAN, defaults.skin)
        assertEquals(ThemeMode.LIGHT, defaults.themeMode)
        assertFalse(defaults.dynamicColor)
        assertEquals(WeekStart.MONDAY, defaults.weekStart)
        assertFalse(defaults.onboardingDone)
        assertTrue(defaults.backupReminder)
        assertNull(defaults.lastAccountId)
        assertFalse(defaults.budgetAlertEnabled)
        assertFalse(defaults.appLockEnabled)
        assertNull(defaults.appLockPinHash)
        assertFalse(defaults.appLockBiometricEnabled)
        assertEquals(AppLockTimeout.ONE_MINUTE, defaults.appLockTimeout)
        assertFalse(defaults.screenshotProtection)
        assertFalse(defaults.databaseEncrypted)
    }
}
