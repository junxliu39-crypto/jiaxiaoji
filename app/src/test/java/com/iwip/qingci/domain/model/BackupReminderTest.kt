package com.iwip.qingci.domain.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 备份提醒判定（方案 6.12）：30 天计时起点、开关、关闭后 7 天静默。 */
class BackupReminderTest {

    private val day = 24L * 60 * 60 * 1000
    private val base = 1_000 * day

    @Test
    fun notDue_beforeThirtyDays_andDueAtThirtyDays() {
        assertFalse(
            BackupReminder.isDue(
                backupReminder = true,
                lastBackupAt = null,
                dismissedAt = null,
                onboardingDoneAt = base,
                now = base + 30 * day - 1,
            ),
        )
        assertTrue(
            BackupReminder.isDue(
                backupReminder = true,
                lastBackupAt = null,
                dismissedAt = null,
                onboardingDoneAt = base,
                now = base + 30 * day,
            ),
        )
    }

    @Test
    fun successfulBackup_resetsTimer() {
        // 首次引导已过 60 天，但 10 天前成功导出过 → 不提醒
        assertFalse(
            BackupReminder.isDue(
                backupReminder = true,
                lastBackupAt = base + 50 * day,
                dismissedAt = null,
                onboardingDoneAt = base,
                now = base + 60 * day,
            ),
        )
        // 上次导出已过 30 天 → 提醒
        assertTrue(
            BackupReminder.isDue(
                backupReminder = true,
                lastBackupAt = base + 10 * day,
                dismissedAt = null,
                onboardingDoneAt = base,
                now = base + 40 * day,
            ),
        )
    }

    @Test
    fun disabledSwitchOrMissingBaseline_neverReminds() {
        assertFalse(
            BackupReminder.isDue(
                backupReminder = false,
                lastBackupAt = null,
                dismissedAt = null,
                onboardingDoneAt = base,
                now = base + 100 * day,
            ),
        )
        // 升级安装且从未备份、无引导时间：不提醒，避免一升级就打扰
        assertFalse(
            BackupReminder.isDue(
                backupReminder = true,
                lastBackupAt = null,
                dismissedAt = null,
                onboardingDoneAt = null,
                now = base + 100 * day,
            ),
        )
    }

    @Test
    fun dismiss_silencesForSevenDays_thenShowsAgain() {
        val now = base + 40 * day
        assertFalse(
            BackupReminder.isDue(
                backupReminder = true,
                lastBackupAt = null,
                dismissedAt = now - 7 * day + 1,
                onboardingDoneAt = base,
                now = now,
            ),
        )
        assertTrue(
            BackupReminder.isDue(
                backupReminder = true,
                lastBackupAt = null,
                dismissedAt = now - 7 * day,
                onboardingDoneAt = base,
                now = now,
            ),
        )
    }
}
