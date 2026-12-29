package com.iwip.qingci.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iwip.qingci.data.prefs.SettingsRepository
import com.iwip.qingci.domain.model.SkinId
import com.iwip.qingci.domain.model.ThemeMode
import com.iwip.qingci.domain.model.WeekStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * 设置存储测试（设备 / 模拟器）：默认值、各设置项写入后的 raw key 与读取往返，
 * 覆盖 5 套皮肤、主题模式、动态取色、周起始日与备份提醒。
 */
@RunWith(AndroidJUnit4::class)
class SettingsRepositoryTest {

    private lateinit var scope: CoroutineScope
    private lateinit var file: File
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var repository: SettingsRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        file = File(context.cacheDir, "settings-test-${UUID.randomUUID()}.preferences_pb")
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        dataStore = PreferenceDataStoreFactory.create(scope = scope) { file }
        repository = SettingsRepository(dataStore)
    }

    @After
    fun tearDown() {
        scope.cancel()
        file.delete()
    }

    @Test
    fun defaults_matchDesignDecisions() = runBlocking {
        val settings = repository.settings.first()
        assertEquals(SkinId.DAILAN, settings.skin)
        assertEquals(ThemeMode.LIGHT, settings.themeMode)
        assertFalse(settings.dynamicColor)
        assertEquals(WeekStart.MONDAY, settings.weekStart)
        assertTrue(settings.backupReminder)
        assertEquals(false, settings.onboardingDone)
        assertNull(settings.currentLedgerId)
    }

    @Test
    fun appearanceAndPreferences_roundTripThroughDataStore() = runBlocking {
        repository.setSkin(SkinId.OUZI)
        repository.setThemeMode(ThemeMode.DARK)
        repository.setDynamicColor(true)
        repository.setWeekStart(WeekStart.SUNDAY)
        repository.setBackupReminder(false)

        val settings = repository.settings.first()
        assertEquals(SkinId.OUZI, settings.skin)
        assertEquals(ThemeMode.DARK, settings.themeMode)
        assertTrue(settings.dynamicColor)
        assertEquals(WeekStart.SUNDAY, settings.weekStart)
        assertFalse(settings.backupReminder)

        // 直接核对落盘 key，保证与后续版本迁移时的键名约定一致
        val raw = dataStore.data.first()
        assertEquals("ouzi", raw[stringPreferencesKey("skin_id")])
        assertEquals("dark", raw[stringPreferencesKey("theme_mode")])
        assertEquals(true, raw[booleanPreferencesKey("dynamic_color")])
        assertEquals("sunday", raw[stringPreferencesKey("week_start")])
        assertEquals(false, raw[booleanPreferencesKey("backup_reminder")])
    }

    @Test
    fun allSkins_persistTheirKeys() = runBlocking {
        SkinId.entries.forEach { skin ->
            repository.setSkin(skin)
            assertEquals(skin, repository.settings.first().skin)
        }
        ThemeMode.entries.forEach { mode ->
            repository.setThemeMode(mode)
            assertEquals(mode, repository.settings.first().themeMode)
        }
        WeekStart.entries.forEach { weekStart ->
            repository.setWeekStart(weekStart)
            assertEquals(weekStart, repository.settings.first().weekStart)
        }
    }

    @Test
    fun backupReminderKeys_roundTrip_andResetAllClearsEverything() = runBlocking {
        // 引导完成时间只在首次写入（作为备份提醒 30 天计时起点），重复调用不覆盖
        repository.setOnboardingDone(true)
        val doneAt = repository.settings.first().onboardingDoneAt
        assertNotNull(doneAt)
        repository.setOnboardingDone(true)
        assertEquals(doneAt, repository.settings.first().onboardingDoneAt)

        repository.setLastBackupAt(111_000L)
        repository.setBannerDismissedAt(222_000L)
        repository.setSkin(SkinId.SHIMO)
        repository.setBackupReminder(false)

        val settings = repository.settings.first()
        assertEquals(111_000L, settings.lastBackupAt)
        assertEquals(222_000L, settings.bannerDismissedAt)
        assertEquals(SkinId.SHIMO, settings.skin)
        assertFalse(settings.backupReminder)

        // 直接核对落盘 key
        val raw = dataStore.data.first()
        assertEquals(111_000L, raw[longPreferencesKey("last_backup_at")])
        assertEquals(222_000L, raw[longPreferencesKey("banner_dismissed_at")])
        assertEquals(doneAt, raw[longPreferencesKey("onboarding_done_at")])

        // 清空全部数据：所有 key 清除、回到默认值
        repository.resetAll()
        val reset = repository.settings.first()
        assertFalse(reset.onboardingDone)
        assertNull(reset.onboardingDoneAt)
        assertNull(reset.lastBackupAt)
        assertNull(reset.bannerDismissedAt)
        assertNull(reset.lastAccountId)
        assertEquals(SkinId.DAILAN, reset.skin)
        assertEquals(ThemeMode.LIGHT, reset.themeMode)
        assertTrue(reset.backupReminder)
        assertTrue(dataStore.data.first().asMap().isEmpty())
    }

    @Test
    fun currentLedgerId_roundTripAndClearedByNullAndResetAll() = runBlocking {
        assertNull(repository.settings.first().currentLedgerId)

        repository.setCurrentLedgerId(42L)
        assertEquals(42L, repository.settings.first().currentLedgerId)
        assertEquals(42L, dataStore.data.first()[longPreferencesKey("current_ledger_id")])

        // 传 null 或非法值（≤0）表示清除选择
        repository.setCurrentLedgerId(null)
        assertNull(repository.settings.first().currentLedgerId)
        assertNull(dataStore.data.first()[longPreferencesKey("current_ledger_id")])

        repository.setCurrentLedgerId(7L)
        repository.setCurrentLedgerId(0L)
        assertNull(repository.settings.first().currentLedgerId)

        repository.setCurrentLedgerId(9L)
        repository.resetAll()
        assertNull(repository.settings.first().currentLedgerId)
        assertTrue(dataStore.data.first().asMap().isEmpty())
    }
}
