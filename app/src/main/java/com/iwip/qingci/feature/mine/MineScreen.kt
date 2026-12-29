package com.iwip.qingci.feature.mine

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iwip.qingci.R
import com.iwip.qingci.core.designsystem.icon.QingciIcons
import com.iwip.qingci.core.designsystem.theme.semanticColors
import com.iwip.qingci.core.util.Money

// 大字体 / 窄屏时按可用宽度自动缩小，避免 200% 字体下截断
private val MineTitleAutoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 16.sp, stepSize = 1.sp)
private val HeroNameAutoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 17.sp, stepSize = 1.sp)
private val HeroBalanceAutoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 28.sp, stepSize = 2.sp)

/**
 * 「我的」聚合页（方案 7.1）：顶部账本卡片（账本名、已记笔数、分类数、本月结余），
 * 下方为账本管理、账户管理、分类管理、周期记账、回收站与设置入口。
 */
@Composable
fun MineScreen(
    onBack: () -> Unit,
    onAccountsClick: () -> Unit,
    onCategoriesClick: () -> Unit,
    onSettingsClick: () -> Unit,
    viewModel: MineViewModel = hiltViewModel(),
    onLedgersClick: () -> Unit = {},
    onRecurringClick: () -> Unit = {},
    onRecycleBinClick: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // 边到边（targetSdk 36）：内容避让状态栏 / 导航栏 / 挖孔
            .safeDrawingPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = QingciIcons.of("chev-left"),
                    contentDescription = stringResource(R.string.common_back),
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(22.dp),
                )
            }
            Text(
                text = stringResource(R.string.mine_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                autoSize = MineTitleAutoSize,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.width(48.dp))
        }

        if (state.loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(strokeWidth = 2.5.dp, color = MaterialTheme.colorScheme.primary)
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp),
            ) {
                Spacer(Modifier.height(4.dp))
                MineHeroCard(state)
                Spacer(Modifier.height(20.dp))
                Text(
                    text = stringResource(R.string.mine_group_ledger),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surface),
                ) {
                    MineEntryRow(
                        icon = "book",
                        title = stringResource(R.string.mine_ledgers),
                        value = stringResource(R.string.mine_ledgers_value, state.ledgerCount),
                        onClick = onLedgersClick,
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                        modifier = Modifier.padding(start = 56.dp, end = 16.dp),
                    )
                    MineEntryRow(
                        icon = "bank",
                        title = stringResource(R.string.mine_accounts),
                        value = stringResource(R.string.mine_accounts_value, state.accountCount),
                        onClick = onAccountsClick,
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                        modifier = Modifier.padding(start = 56.dp, end = 16.dp),
                    )
                    MineEntryRow(
                        icon = "tag",
                        title = stringResource(R.string.mine_categories),
                        value = stringResource(R.string.mine_categories_value, state.categoryCount),
                        onClick = onCategoriesClick,
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                        modifier = Modifier.padding(start = 56.dp, end = 16.dp),
                    )
                    MineEntryRow(
                        icon = "repeat",
                        title = stringResource(R.string.mine_recurring),
                        value = stringResource(R.string.mine_recurring_value, state.recurringCount),
                        onClick = onRecurringClick,
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                        modifier = Modifier.padding(start = 56.dp, end = 16.dp),
                    )
                    MineEntryRow(
                        icon = "trash",
                        title = stringResource(R.string.mine_recycle_bin),
                        value = stringResource(R.string.mine_recycle_bin_value, state.trashCount),
                        onClick = onRecycleBinClick,
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                        modifier = Modifier.padding(start = 56.dp, end = 16.dp),
                    )
                    MineEntryRow(
                        icon = "settings",
                        title = stringResource(R.string.mine_settings),
                        value = stringResource(
                            R.string.mine_settings_value,
                            state.skin.label,
                            state.themeMode.label,
                        ),
                        onClick = onSettingsClick,
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.mine_footer),
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                Spacer(Modifier.height(28.dp))
            }
        }
    }
}

@Composable
private fun MineHeroCard(state: MineUiState) {
    val semantic = MaterialTheme.semanticColors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(semantic.heroStart, semantic.heroEnd)))
            .padding(horizontal = 18.dp, vertical = 18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(semantic.onHero.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = QingciIcons.of(state.ledgerIcon),
                    contentDescription = null,
                    tint = semantic.onHero,
                    modifier = Modifier.size(21.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = state.ledgerName,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
                    color = semantic.onHero,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = HeroNameAutoSize,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.mine_ledger_sub, state.txnCount, state.categoryCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.onHero.copy(alpha = 0.8f),
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = stringResource(R.string.mine_month_balance),
            style = MaterialTheme.typography.bodySmall,
            color = semantic.onHero.copy(alpha = 0.8f),
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = Money.format(state.monthBalance),
            style = MaterialTheme.typography.headlineMedium.copy(
                fontSize = 28.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = semantic.onHero,
            maxLines = 1,
            autoSize = HeroBalanceAutoSize,
        )
    }
}

@Composable
private fun MineEntryRow(
    icon: String,
    title: String,
    value: String,
    onClick: () -> Unit,
) {
    val largeFont = MineA11y.isLargeFont(LocalDensity.current.fontScale)
    val spoken = MineA11y.entryLabel(title, value)
    val rowClick = onClick
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = spoken
                onClick {
                    rowClick()
                    true
                }
            }
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = QingciIcons.of(icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        if (largeFont) {
            // 200% 字体：右侧值换行到标题下方，避免挤压入口标题
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onBackground,
                )
                if (value.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            if (value.isNotEmpty()) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(4.dp))
        Icon(
            imageVector = QingciIcons.of("chev-right"),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(16.dp),
        )
    }
}
