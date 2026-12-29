package com.iwip.qingci.feature.settings

import com.iwip.qingci.domain.model.AppLockTimeout
import com.iwip.qingci.domain.model.AppSettings
import com.iwip.qingci.domain.model.SkinId
import com.iwip.qingci.domain.model.ThemeMode
import com.iwip.qingci.domain.model.WeekStart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** 设置页状态映射：DataStore 设置逐项透传到界面状态。 */
class SettingsUiStateTest {

    @Test
    fun mapsAllAppearanceAndPreferenceFields() {
        val settings = AppSettings(
            skin = SkinId.NUANTAO,
            themeMode = ThemeMode.DARK,
            dynamicColor = true,
            weekStart = WeekStart.SUNDAY,
            backupReminder = false,
        )

        val state = settings.toSettingsUiState()

        assertFalse(state.loading)
        assertEquals(SkinId.NUANTAO, state.skin)
        assertEquals(ThemeMode.DARK, state.themeMode)
        assertEquals(true, state.dynamicColor)
        assertEquals(WeekStart.SUNDAY, state.weekStart)
        assertEquals(false, state.backupReminder)
    }

    @Test
    fun defaultsMatchAppSettingsDefaults() {
        val state = AppSettings().toSettingsUiState()

        assertFalse(state.loading)
        assertEquals(SkinId.DAILAN, state.skin)
        assertEquals(ThemeMode.LIGHT, state.themeMode)
        assertEquals(false, state.dynamicColor)
        assertEquals(WeekStart.MONDAY, state.weekStart)
        assertEquals(true, state.backupReminder)
    }

    @Test
    fun mapsSecurityFields() {
        val settings = AppSettings(
            appLockEnabled = true,
            appLockPinHash = "v1\$1000\$c2FsdA\$aGFzaA",
            appLockBiometricEnabled = true,
            appLockTimeout = AppLockTimeout.FIVE_MINUTES,
            screenshotProtection = true,
            databaseEncrypted = true,
        )

        val state = settings.toSettingsUiState()

        assertEquals(true, state.appLockEnabled)
        assertEquals(true, state.appLockBiometricEnabled)
        assertEquals(AppLockTimeout.FIVE_MINUTES, state.appLockTimeout)
        assertEquals(true, state.screenshotProtection)
        assertEquals(true, state.databaseEncrypted)
    }

    @Test
    fun securityDefaults_matchAppSettingsDefaults() {
        val state = AppSettings().toSettingsUiState()

        assertFalse(state.appLockEnabled)
        assertFalse(state.appLockBiometricEnabled)
        assertEquals(AppLockTimeout.ONE_MINUTE, state.appLockTimeout)
        assertFalse(state.screenshotProtection)
        assertFalse(state.databaseEncrypted)
        assertFalse(state.dbRekeying)
    }

}
