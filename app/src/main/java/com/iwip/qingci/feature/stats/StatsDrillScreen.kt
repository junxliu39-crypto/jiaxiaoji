package com.iwip.qingci.feature.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iwip.qingci.R
import com.iwip.qingci.core.designsystem.icon.QingciIcons
import com.iwip.qingci.core.designsystem.theme.LocalQingciPalette
import com.iwip.qingci.core.designsystem.theme.adaptiveCustomColor
import com.iwip.qingci.core.designsystem.theme.parseHexColor
import com.iwip.qingci.core.designsystem.theme.semanticColors
import com.iwip.qingci.core.util.DateUtil
import com.iwip.qingci.core.util.Money
import com.iwip.qingci.domain.model.BillDayGroup
import com.iwip.qingci.domain.model.BillItem
import com.iwip.qingci.domain.model.StatsMetric
import com.iwip.qingci.domain.model.TxnType

/** 200% 字体缩放时关键文字在可用宽度内逐级缩小，不截断金额与标题（方案 7.2 / 9.4）。 */
private val DrillTitleAutoSize = TextAutoSize.StepBased(minFontSize = 13.sp, maxFontSize = 22.sp, stepSize = 1.sp)
private val DrillTotalAutoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 16.sp, stepSize = 1.sp)
private val DrillDayTotalAutoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 11.sp, stepSize = 1.sp)
private val DrillAmountAutoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 14.sp, stepSize = 1.sp)

/**
 * 统计下钻明细页：统计页点击趋势柱（某日 / 某月）或分类排行后进入，
 * 只读展示该区间 / 口径 / 分类下的流水（按日分组），点击行进入记一笔编辑页。
 */
@Composable
fun StatsDrillScreen(
    onBack: () -> Unit,
    onTxnClick: (Long) -> Unit,
    viewModel: StatsDrillViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val today = remember { DateUtil.today() }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // 边到边（targetSdk 36）：内容避让状态栏 / 导航栏 / 挖孔
            .safeDrawingPadding(),
    ) {
        DrillTopBar(
            title = state.title,
            metric = state.metric,
            onBack = onBack,
        )
        when {
            state.loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(strokeWidth = 2.5.dp, color = MaterialTheme.colorScheme.primary)
                }
            }
            !state.hasData -> {
                EmptyDrill(modifier = Modifier.weight(1f))
            }
            else -> {
                DrillSummary(
                    state = state,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
                ) {
                    state.groups.forEach { group ->
                        item(key = "day-${group.epochDay}") {
                            DrillDaySection(
                                group = group,
                                metric = state.metric,
                                today = today,
                                onTxnClick = onTxnClick,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DrillTopBar(
    title: String,
    metric: StatsMetric,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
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
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            autoSize = DrillTitleAutoSize,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        MetricTag(metric)
    }
}

@Composable
private fun MetricTag(metric: StatsMetric) {
    val semantic = MaterialTheme.semanticColors
    val (labelRes, color) = if (metric == StatsMetric.EXPENSE) {
        R.string.stats_metric_expense to MaterialTheme.colorScheme.primary
    } else {
        R.string.stats_metric_income to semantic.income
    }
    Text(
        text = stringResource(labelRes),
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
private fun DrillSummary(
    state: StatsDrillUiState,
    modifier: Modifier = Modifier,
) {
    val semantic = MaterialTheme.semanticColors
    val totalColor = when {
        state.total < 0 -> semantic.danger
        state.metric == StatsMetric.INCOME -> semantic.income
        else -> MaterialTheme.colorScheme.onBackground
    }
    val footnote = stringResource(
        if (state.metric == StatsMetric.EXPENSE) R.string.stats_footnote_expense else R.string.stats_drill_footnote_income,
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            text = stringResource(R.string.stats_drill_total, state.count, Money.format(state.total)),
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = totalColor,
            maxLines = 1,
            autoSize = DrillTotalAutoSize,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = footnote,
            style = MaterialTheme.typography.labelSmall,
            color = semantic.textTertiary,
        )
    }
}

@Composable
private fun DrillDaySection(
    group: BillDayGroup,
    metric: StatsMetric,
    today: Long,
    onTxnClick: (Long) -> Unit,
) {
    val tertiary = MaterialTheme.semanticColors.textTertiary
    val dayTotal = if (metric == StatsMetric.EXPENSE) group.expenseTotal else group.incomeTotal
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = DateUtil.formatDayHeading(group.epochDay, today),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = Money.format(dayTotal),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = tertiary,
                maxLines = 1,
                autoSize = DrillDayTotalAutoSize,
                modifier = Modifier.widthIn(max = 132.dp),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surface),
        ) {
            group.items.forEachIndexed { index, item ->
                if (index > 0) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                        modifier = Modifier.padding(start = 60.dp),
                    )
                }
                DrillTxnRow(item = item, onClick = { onTxnClick(item.id) })
            }
        }
    }
}

@Composable
private fun DrillTxnRow(
    item: BillItem,
    onClick: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val semantic = MaterialTheme.semanticColors
    val isDark = LocalQingciPalette.current.isDark
    val tint = adaptiveCustomColor(parseHexColor(item.categoryColor, primary), isDark)
    val title = item.categoryName ?: stringResource(R.string.bills_category_unknown)
    val subtitle = buildList {
        item.note.takeIf { it.isNotBlank() }?.let(::add)
        item.accountName?.takeIf { it.isNotBlank() }?.let(::add)
    }.joinToString(" · ")

    val amountText: String
    val amountColor: Color
    when (item.type) {
        TxnType.INCOME -> {
            amountText = "+" + Money.format(item.amount)
            amountColor = semantic.income
        }
        TxnType.REFUND -> {
            amountText = "+" + Money.format(item.amount)
            amountColor = semantic.refund
        }
        else -> {
            amountText = "-" + Money.format(item.amount)
            amountColor = semantic.expense
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(tint.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = QingciIcons.of(item.categoryIcon),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(19.dp),
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (item.type == TxnType.REFUND) {
                    Spacer(Modifier.width(5.dp))
                    RefundBadge()
                }
            }
            if (subtitle.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = amountText,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = amountColor,
            maxLines = 1,
            autoSize = DrillAmountAutoSize,
            modifier = Modifier.widthIn(max = 132.dp),
        )
    }
}

@Composable
private fun RefundBadge() {
    val color = MaterialTheme.semanticColors.refund
    Text(
        text = stringResource(R.string.bills_tag_refund),
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .border(1.dp, color, RoundedCornerShape(4.dp))
            .padding(horizontal = 3.dp),
    )
}

@Composable
private fun EmptyDrill(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = QingciIcons.of("receipt"),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.stats_drill_empty),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.stats_drill_empty_sub),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
    }
}
