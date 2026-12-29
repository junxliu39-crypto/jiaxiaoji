package com.iwip.qingci.domain.model

/**
 * 备份提醒判定（方案 6.12）：
 * - 超过 [REMIND_AFTER_MS]（30 天）未成功导出 CSV / 备份 JSON 时，在明细页顶部显示可关闭的提示条；
 * - 每次成功导出 / 备份会更新 `lastBackupAt` 重置计时；
 * - 用户关闭提示条后 [SILENCE_AFTER_DISMISS_MS]（7 天）内不再出现；
 * - 从未备份过时以完成首次引导的时间为计时起点（升级安装且两者都缺失时不提醒，避免一升级就打扰）。
 */
object BackupReminder {
    const val REMIND_AFTER_MS: Long = 30L * 24 * 60 * 60 * 1000
    const val SILENCE_AFTER_DISMISS_MS: Long = 7L * 24 * 60 * 60 * 1000

    fun isDue(
        backupReminder: Boolean,
        lastBackupAt: Long?,
        dismissedAt: Long?,
        onboardingDoneAt: Long?,
        now: Long,
    ): Boolean {
        if (!backupReminder) return false
        val baseline = lastBackupAt ?: onboardingDoneAt ?: return false
        if (now - baseline < REMIND_AFTER_MS) return false
        if (dismissedAt != null && now - dismissedAt < SILENCE_AFTER_DISMISS_MS) return false
        return true
    }
}
