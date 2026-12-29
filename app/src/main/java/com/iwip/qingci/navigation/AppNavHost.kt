package com.iwip.qingci.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.iwip.qingci.feature.about.AboutScreen
import com.iwip.qingci.feature.about.LicensesScreen
import com.iwip.qingci.feature.about.PrivacyScreen
import com.iwip.qingci.feature.accounts.AccountsScreen
import com.iwip.qingci.feature.bills.BillsScreen
import com.iwip.qingci.feature.budget.BudgetScreen
import com.iwip.qingci.feature.categories.CategoriesScreen
import com.iwip.qingci.feature.editor.EditorScreen
import com.iwip.qingci.feature.ledger.LedgerScreen
import com.iwip.qingci.feature.mine.MineScreen
import com.iwip.qingci.feature.onboarding.OnboardingScreen
import com.iwip.qingci.feature.recurring.RecurringScreen
import com.iwip.qingci.feature.recycle.RecycleBinScreen
import com.iwip.qingci.feature.settings.SettingsScreen
import com.iwip.qingci.feature.stats.StatsDrillScreen
import com.iwip.qingci.feature.stats.StatsScreen
import kotlinx.serialization.Serializable

/**
 * 类型安全路由（Navigation Compose 2.8+，参数对象用 @Serializable 声明，不用字符串拼接）。
 * M1：首次引导 / 明细 / 记一笔（[AppRoute.Editor.txnId] 为空是新增，非空为编辑）/ 我的 / 账户管理 / 分类管理 / 设置。
 * M2：统计（[AppRoute.Stats]）与统计下钻（[AppRoute.StatsDrill]，按区间 / 口径 / 分类查看流水）、预算（[AppRoute.Budget]）。
 * 其余（账本管理等）随 M2–M3 追加。
 */
@Serializable
sealed interface AppRoute {
    @Serializable
    data object Onboarding : AppRoute

    @Serializable
    data object Bills : AppRoute

    /**
     * 记一笔 / 编辑 / 记退款同一页：
     * - `txnId` 为 null 新增，非空编辑该流水；
     * - `refundOfTxnId` 非空表示从该原支出发起一笔新退款（关联 `refund_of_txn_id`）；
     * - `voiceText` 非空表示首页按住说话已识别并解析清楚：进入后把该转写文本交给本地解析器预填表单
     *   （不直接入账，由用户核对后点「保存」）。
     */
    @Serializable
    data class Editor(
        val txnId: Long? = null,
        val refundOfTxnId: Long? = null,
        val voiceText: String? = null,
    ) : AppRoute

    /** 「我的」聚合页：账户管理 / 分类管理入口 */
    @Serializable
    data object Mine : AppRoute

    @Serializable
    data object Accounts : AppRoute

    @Serializable
    data object Categories : AppRoute

    /** 账本管理（M3）：未归档列表拖拽排序、切换当前账本、新建 / 编辑 / 归档 / 恢复 / 彻底删除 */
    @Serializable
    data object Ledgers : AppRoute

    /** 周期记账（M3）：当前账本规则列表、新建 / 编辑、暂停 / 恢复（两种恢复方式）与删除 */
    @Serializable
    data object Recurring : AppRoute

    /** 回收站（M3）：当前账本软删除流水，30 天内可恢复 / 彻底删除 / 清空，到期自动物理清理 */
    @Serializable
    data object RecycleBin : AppRoute

    /** 设置页：外观（皮肤 / 模式 / 动态取色）、周起始日、备份提醒、关于入口 */
    @Serializable
    data object Settings : AppRoute

    /** 关于页（M4）：版本、隐私说明 / 开源许可入口、连点 7 次解锁的数据库诊断入口 */
    @Serializable
    data object About : AppRoute

    /** 完整的离线与隐私说明（M4，方案 6.15 / 9.2 / 13.3） */
    @Serializable
    data object Privacy : AppRoute

    /** 开源许可清单（M4，方案 6.16 / 13.3） */
    @Serializable
    data object Licenses : AppRoute

    /** 统计页（M2）：月度 / 年度、支出 / 收入、总览 / 分类排行 / 趋势 */
    @Serializable
    data object Stats : AppRoute

    /** 预算页（M2）：当月总预算与分类预算、进度阈值配色、超支提示 */
    @Serializable
    data object Budget : AppRoute

    /** 统计下钻：闭区间 [startDay, endDay] + 口径 + 可选分类过滤，属性名与 StatsDrillViewModel 参数键一致 */
    @Serializable
    data class StatsDrill(
        val startDay: Long,
        val endDay: Long,
        val metricKey: String,
        val categoryId: Long? = null,
        val title: String,
    ) : AppRoute
}

/** 记一笔 / 编辑保存后回传明细页的键（SavedStateHandle）。 */
object EditorResultKeys {
    const val TXN_ID = "editor_saved_txn_id"
    const val TXN_AMOUNT = "editor_saved_txn_amount"
    const val IS_EDIT = "editor_saved_is_edit"

    /** 语音确认 / 语音预填草稿保存：明细页撤销走物理删除（不进回收站） */
    const val VIA_VOICE = "editor_saved_via_voice"
}

@Composable
fun AppNavHost(
    onboardingDone: Boolean,
    onDataCleared: () -> Unit = {},
    navController: NavHostController = rememberNavController(),
) {
    // 仅首次组合时决定起始页，后续设置变化不重建图
    val startDestination: AppRoute = remember {
        if (onboardingDone) AppRoute.Bills else AppRoute.Onboarding
    }
    NavHost(
        navController = navController,
        startDestination = startDestination,
    ) {
        composable<AppRoute.Onboarding> {
            OnboardingScreen(
                onFinished = {
                    navController.navigate(AppRoute.Bills) {
                        popUpTo<AppRoute.Onboarding> { inclusive = true }
                        launchSingleTop = true
                    }
                },
            )
        }

        composable<AppRoute.Bills> { entry ->
            val savedTxnId by entry.savedStateHandle
                .getStateFlow(EditorResultKeys.TXN_ID, -1L)
                .collectAsStateWithLifecycle()
            val savedAmount by entry.savedStateHandle
                .getStateFlow(EditorResultKeys.TXN_AMOUNT, 0L)
                .collectAsStateWithLifecycle()
            val savedIsEdit by entry.savedStateHandle
                .getStateFlow(EditorResultKeys.IS_EDIT, false)
                .collectAsStateWithLifecycle()
            val savedViaVoice by entry.savedStateHandle
                .getStateFlow(EditorResultKeys.VIA_VOICE, false)
                .collectAsStateWithLifecycle()
            BillsScreen(
                onAddClick = { navController.navigate(AppRoute.Editor()) },
                // 首页按住说话：识别并在本地解析清楚后才跳转记一笔并预填，不直接入账
                onVoiceRecognized = { text -> navController.navigate(AppRoute.Editor(voiceText = text)) },
                onTxnClick = { txnId -> navController.navigate(AppRoute.Editor(txnId = txnId)) },
                onStatsClick = { navController.navigate(AppRoute.Stats) },
                onBudgetClick = { navController.navigate(AppRoute.Budget) },
                onMineClick = { navController.navigate(AppRoute.Mine) },
                onManageLedgers = { navController.navigate(AppRoute.Ledgers) },
                onBackupClick = { navController.navigate(AppRoute.Settings) },
                savedTxnId = savedTxnId,
                savedTxnAmount = savedAmount,
                savedIsEdit = savedIsEdit,
                savedViaVoice = savedViaVoice,
                onSavedResultConsumed = {
                    entry.savedStateHandle.remove<Long>(EditorResultKeys.TXN_ID)
                    entry.savedStateHandle.remove<Long>(EditorResultKeys.TXN_AMOUNT)
                    entry.savedStateHandle.remove<Boolean>(EditorResultKeys.IS_EDIT)
                    entry.savedStateHandle.remove<Boolean>(EditorResultKeys.VIA_VOICE)
                },
            )
        }

        composable<AppRoute.Mine> {
            MineScreen(
                onBack = { navController.popBackStack() },
                onAccountsClick = { navController.navigate(AppRoute.Accounts) },
                onCategoriesClick = { navController.navigate(AppRoute.Categories) },
                onSettingsClick = { navController.navigate(AppRoute.Settings) },
                onLedgersClick = { navController.navigate(AppRoute.Ledgers) },
                onRecurringClick = { navController.navigate(AppRoute.Recurring) },
                onRecycleBinClick = { navController.navigate(AppRoute.RecycleBin) },
            )
        }

        composable<AppRoute.Stats> {
            StatsScreen(
                onBack = { navController.popBackStack() },
                onAddClick = { navController.navigate(AppRoute.Editor()) },
                onDrill = { target ->
                    navController.navigate(
                        AppRoute.StatsDrill(
                            startDay = target.startDay,
                            endDay = target.endDay,
                            metricKey = target.metric.key,
                            categoryId = target.categoryId,
                            title = target.title,
                        ),
                    )
                },
            )
        }

        composable<AppRoute.Budget> {
            BudgetScreen(onBack = { navController.popBackStack() })
        }

        composable<AppRoute.StatsDrill> {
            StatsDrillScreen(
                onBack = { navController.popBackStack() },
                onTxnClick = { txnId -> navController.navigate(AppRoute.Editor(txnId = txnId)) },
            )
        }

        composable<AppRoute.Settings> {
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onCleared = onDataCleared,
                onAboutClick = { navController.navigate(AppRoute.About) },
            )
        }

        composable<AppRoute.About> {
            AboutScreen(
                onBack = { navController.popBackStack() },
                onPrivacyClick = { navController.navigate(AppRoute.Privacy) },
                onLicensesClick = { navController.navigate(AppRoute.Licenses) },
            )
        }

        composable<AppRoute.Privacy> {
            PrivacyScreen(onBack = { navController.popBackStack() })
        }

        composable<AppRoute.Licenses> {
            LicensesScreen(onBack = { navController.popBackStack() })
        }

        composable<AppRoute.Accounts> {
            AccountsScreen(onBack = { navController.popBackStack() })
        }

        composable<AppRoute.Categories> {
            CategoriesScreen(onBack = { navController.popBackStack() })
        }

        composable<AppRoute.Ledgers> {
            LedgerScreen(onBack = { navController.popBackStack() })
        }

        composable<AppRoute.Recurring> {
            RecurringScreen(onBack = { navController.popBackStack() })
        }

        composable<AppRoute.RecycleBin> {
            RecycleBinScreen(onBack = { navController.popBackStack() })
        }

        composable<AppRoute.Editor> {
            EditorScreen(
                onClose = { navController.popBackStack() },
                onSaved = { txnId, amountCents, isEdit, viaVoice ->
                    navController.previousBackStackEntry?.savedStateHandle?.apply {
                        set(EditorResultKeys.TXN_ID, txnId)
                        set(EditorResultKeys.TXN_AMOUNT, amountCents)
                        set(EditorResultKeys.IS_EDIT, isEdit)
                        set(EditorResultKeys.VIA_VOICE, viaVoice)
                    }
                    navController.popBackStack()
                },
                onStartRefund = { originalId ->
                    // 从原支出编辑页进入记退款：替换当前编辑页，返回不再回到原支出编辑页
                    navController.navigate(AppRoute.Editor(refundOfTxnId = originalId)) {
                        popUpTo<AppRoute.Editor> { inclusive = true }
                    }
                },
            )
        }
    }
}
