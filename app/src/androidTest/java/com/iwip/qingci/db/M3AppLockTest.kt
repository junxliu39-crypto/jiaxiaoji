package com.iwip.qingci.db

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iwip.qingci.core.security.PinHasher
import com.iwip.qingci.data.prefs.SettingsRepository
import com.iwip.qingci.domain.model.AppLockTimeout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * M3 应用锁与截图保护存储测试（设备 / 模拟器）：DataStore 默认值、开启写入 PIN 哈希并重置生物识别、
 * 选项独立更新与关闭清除、清空全部数据（resetAll）重置全部安全设置。
 * 锁屏界面、PIN 键盘、生物识别弹窗与 FLAG_SECURE 需真机手工验收。
 */
@RunWith(AndroidJUnit4::class)
class M3AppLockTest {

    private lateinit var scope: CoroutineScope
    private lateinit var file: File
    private lateinit var settingsRepository: SettingsRepository

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        file = File(context.cacheDir, "app-lock-test-${UUID.randomUUID()}.preferences_pb")
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = scope) { file }
        settingsRepository = SettingsRepository(dataStore)
    }

    @After
    fun tearDown() {
        scope.cancel()
        file.delete()
    }

    @Test
    fun defaults_appLockOffWithoutScreenshotProtection() = runBlocking {
        val settings = settingsRepository.settings.first()
        assertFalse(settings.appLockEnabled)
        assertNull(settings.appLockPinHash)
        assertFalse(settings.appLockBiometricEnabled)
        assertEquals(AppLockTimeout.ONE_MINUTE, settings.appLockTimeout)
        assertFalse(settings.screenshotProtection)
        assertFalse(settings.databaseEncrypted)
    }

    @Test
    fun enableAppLock_storesHashAndResetsBiometric() = runBlocking {
        val record = PinHasher.hash("123456", iterations = 1_000)
        settingsRepository.setAppLockBiometricEnabled(true)
        settingsRepository.enableAppLock(record)

        val settings = settingsRepository.settings.first()
        assertTrue(settings.appLockEnabled)
        assertEquals(record, settings.appLockPinHash)
        // 开启时先关闭生物识别（需用户在应用锁开启后手动再开启）
        assertFalse(settings.appLockBiometricEnabled)
        assertTrue(PinHasher.verify("123456", settings.appLockPinHash))
        assertFalse(PinHasher.verify("123457", settings.appLockPinHash))
    }

    @Test
    fun optionsUpdateIndependently_andDisableClearsPin() = runBlocking {
        settingsRepository.enableAppLock(PinHasher.hash("000000", iterations = 1_000))
        settingsRepository.setAppLockBiometricEnabled(true)
        settingsRepository.setAppLockTimeout(AppLockTimeout.FIVE_MINUTES)
        settingsRepository.setScreenshotProtection(true)

        var settings = settingsRepository.settings.first()
        assertTrue(settings.appLockBiometricEnabled)
        assertEquals(AppLockTimeout.FIVE_MINUTES, settings.appLockTimeout)
        assertTrue(settings.screenshotProtection)

        // 关闭应用锁：清除 PIN 哈希与生物识别，自动锁定时机与截图保护保留
        settingsRepository.clearAppLock()
        settings = settingsRepository.settings.first()
        assertFalse(settings.appLockEnabled)
        assertNull(settings.appLockPinHash)
        assertFalse(settings.appLockBiometricEnabled)
        assertEquals(AppLockTimeout.FIVE_MINUTES, settings.appLockTimeout)
        assertTrue(settings.screenshotProtection)
    }

    @Test
    fun resetAll_clearsAppLockAndScreenshotProtection() = runBlocking {
        settingsRepository.enableAppLock(PinHasher.hash("111111", iterations = 1_000))
        settingsRepository.setAppLockBiometricEnabled(true)
        settingsRepository.setAppLockTimeout(AppLockTimeout.IMMEDIATE)
        settingsRepository.setScreenshotProtection(true)
        settingsRepository.markDbEncryptionEnabled("v1:AAAA:BBBB")

        settingsRepository.resetAll()

        val settings = settingsRepository.settings.first()
        assertFalse(settings.appLockEnabled)
        assertNull(settings.appLockPinHash)
        assertFalse(settings.appLockBiometricEnabled)
        assertEquals(AppLockTimeout.ONE_MINUTE, settings.appLockTimeout)
        assertFalse(settings.screenshotProtection)
        assertFalse(settings.databaseEncrypted)
    }
}
