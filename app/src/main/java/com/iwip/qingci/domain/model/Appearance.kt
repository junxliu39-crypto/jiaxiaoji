package com.iwip.qingci.domain.model

/** 5 套内置皮肤（色值定义在设计系统 QingciPalette；DataStore 持久化 key 字符串）。 */
enum class SkinId(val key: String, val label: String) {
    DAILAN("dailan", "黛蓝"),
    QINGCI("qingci", "青瓷"),
    NUANTAO("nuantao", "暖陶"),
    OUZI("ouzi", "藕紫"),
    SHIMO("shimo", "石墨"),
    ;

    companion object {
        private val byKey = entries.associateBy { it.key }
        fun fromKey(key: String?): SkinId = key?.let(byKey::get) ?: DAILAN
    }
}

enum class ThemeMode(val key: String, val label: String) {
    SYSTEM("system", "跟随系统"),
    LIGHT("light", "浅色"),
    DARK("dark", "深色"),
    ;

    companion object {
        private val byKey = entries.associateBy { it.key }
        fun fromKey(key: String?): ThemeMode = key?.let(byKey::get) ?: LIGHT
    }
}

/** 周起始日（方案 6.16 / 3.x「时区与周起始」）：影响日历与按周统计，默认周一。 */
enum class WeekStart(val key: String, val label: String) {
    MONDAY("monday", "周一"),
    SUNDAY("sunday", "周日"),
    ;

    companion object {
        private val byKey = entries.associateBy { it.key }
        fun fromKey(key: String?): WeekStart = key?.let(byKey::get) ?: MONDAY
    }
}

/** 应用级设置（DataStore 持久化）：外观 + 引导标记 + 记账偏好。 */
data class AppSettings(
    val skin: SkinId = SkinId.DAILAN,
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    /** 动态取色（Android 12+，默认关）：开启后系统壁纸配色优先于皮肤（方案 7.4） */
    val dynamicColor: Boolean = false,
    /** 周起始日（默认周一） */
    val weekStart: WeekStart = WeekStart.MONDAY,
    val onboardingDone: Boolean = false,
    /** 首次完成引导的时间（毫秒）：备份提醒 30 天计时的起点 */
    val onboardingDoneAt: Long? = null,
    /** 备份提醒（默认开；M2 接入超 30 天未备份提醒） */
    val backupReminder: Boolean = true,
    /** 上次成功导出 CSV / 备份 JSON 的时间（毫秒）：超过 30 天未备份时提醒（方案 6.12） */
    val lastBackupAt: Long? = null,
    /** 用户关闭备份提醒条的时间（毫秒）：关闭后 7 天内不再出现 */
    val bannerDismissedAt: Long? = null,
    /** 上次记一笔使用的账户 id（为 null 或账户失效时回退到排序最前的账户） */
    val lastAccountId: Long? = null,
    /** 当前选中的账本 id（M3 账本切换）：为 null / 已归档 / 已删除时回退到排序最前的未归档账本 */
    val currentLedgerId: Long? = null,
    /** 预算超支提醒开关（默认关，设置页开启；方案 6.8）：开启后保存流水时检查当月预算阈值并发本地通知 */
    val budgetAlertEnabled: Boolean = false,
    /** 应用锁开关（默认关，设置页安全分组开启；方案 6.13）：进入应用或从后台超时返回需验证 PIN / 生物识别 */
    val appLockEnabled: Boolean = false,
    /** 应用锁 PIN 的 PBKDF2 记录（`v1$迭代$盐$哈希`）：仅 AppLockManager 校验用，不展示、不进备份 */
    val appLockPinHash: String? = null,
    /** 应用锁生物识别（指纹 / 面容，需设备支持且已录入；优先于 PIN，失败回退 PIN） */
    val appLockBiometricEnabled: Boolean = false,
    /** 应用锁自动锁定时机：从后台回到前台超过该时长需重新验证（默认 1 分钟） */
    val appLockTimeout: AppLockTimeout = AppLockTimeout.ONE_MINUTE,
    /** 截图保护（默认关，独立于应用锁）：FLAG_SECURE 禁止截屏 / 录屏并隐藏最近任务预览 */
    val screenshotProtection: Boolean = false,
    /** 数据库加密（默认关，高级选项；需先开启应用锁）：SQLCipher 加密数据库文件，开启期间禁止关闭应用锁 */
    val databaseEncrypted: Boolean = false,
)
