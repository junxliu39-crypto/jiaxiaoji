package com.iwip.qingci.feature.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iwip.qingci.R
import com.iwip.qingci.core.designsystem.icon.QingciIcons
import com.iwip.qingci.core.designsystem.theme.LocalQingciPalette
import com.iwip.qingci.core.designsystem.theme.QingciTheme
import com.iwip.qingci.core.designsystem.theme.adaptiveCustomColor
import com.iwip.qingci.core.designsystem.theme.parseHexColor
import com.iwip.qingci.core.designsystem.theme.semanticColors
import com.iwip.qingci.core.util.Money
import com.iwip.qingci.domain.model.StatsBucket
import com.iwip.qingci.domain.model.StatsCalculator
import com.iwip.qingci.domain.model.StatsCategoryAmount
import com.iwip.qingci.domain.model.StatsCategoryMeta
import com.iwip.qingci.domain.model.StatsCategoryTotal
import com.iwip.qingci.domain.model.StatsDayAmount
import com.iwip.qingci.domain.model.StatsDimension
import com.iwip.qingci.domain.model.StatsDrillTarget
import com.iwip.qingci.domain.model.StatsDrillTargets
import com.iwip.qingci.domain.model.StatsMetric
import com.iwip.qingci.domain.model.StatsPeriod
import com.iwip.qingci.domain.model.StatsSummary
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/** 200% 字体缩放时关键数字不截断：在可用宽度内由上限字号逐级缩小（方案 7.2 / 9.4）。 */
private val OverviewAmountAutoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 22.sp, stepSize = 1.sp)
private val SummaryAmountAutoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 14.sp, stepSize = 1.sp)
private val RankAmountAutoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 14.sp, stepSize = 1.sp)
private val SmallLabelAutoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 11.sp, stepSize = 1.sp)
private val DonutPercentAutoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 16.sp, stepSize = 1.sp)
private val PeriodLabelAutoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 16.sp, stepSize = 1.sp)
private val AxisLabelAutoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 11.sp, stepSize = 1.sp)

/** 字体缩放达到该阈值时，期间切换栏折成两行，避免 200% 字号下挤在一行。 */
private const val LARGE_FONT_SCALE = 1.5f

/**
 * 统计页（方案 6.7）：单账本，月度 / 年度两个维度，支出 / 收入两个口径。
 * - 总览卡：收支结余三列 + 环形图（点击扇区高亮，中心显示分类名与占比）+ 笔数 / 分类数 / 最高分类；
 * - 分类排行：金额、占比条、笔数、平均，点击下钻到该分类当期流水；
 * - 趋势：月内每日或年度 12 个月柱状图，今天 / 本月高亮，点击柱下钻到对应区间流水；
 * - 空状态：无数据时不显示 0 值图表，给「记一笔」入口；总额 ≤ 0 时不画环形图并提示。
 */
@Composable
fun StatsScreen(
    onBack: () -> Unit,
    onAddClick: () -> Unit,
    onDrill: (StatsDrillTarget) -> Unit,
    viewModel: StatsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // 边到边（targetSdk 36）：内容避让状态栏 / 导航栏 / 挖孔，背景仍铺满
            .safeDrawingPadding(),
    ) {
        StatsTopBar(
            metric = state.metric,
            onBack = onBack,
            onSelectMetric = viewModel::setMetric,
        )
        PeriodBar(
            period = state.period,
            canGoPrevious = state.canGoPrevious,
            canGoNext = state.canGoNext,
            onSelectDimension = viewModel::setDimension,
            onPrev = viewModel::previousPeriod,
            onNext = viewModel::nextPeriod,
        )
        when {
            state.loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(strokeWidth = 2.5.dp, color = MaterialTheme.colorScheme.primary)
                }
            }
            !state.summary.hasData -> {
                EmptyStats(
                    state = state,
                    onAddClick = onAddClick,
                    modifier = Modifier.weight(1f),
                )
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "overview") { OverviewCard(state = state) }
                    item(key = "rank") { RankCard(state = state, onDrill = onDrill) }
                    item(key = "trend") { TrendCard(state = state, onDrill = onDrill) }
                }
            }
        }
    }
}

@Composable
private fun StatsTopBar(
    metric: StatsMetric,
    onBack: () -> Unit,
    onSelectMetric: (StatsMetric) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 14.dp, top = 8.dp, bottom = 2.dp),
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
            text = stringResource(R.string.stats_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        SegmentedSwitch(
            options = listOf(
                StatsMetric.EXPENSE to stringResource(R.string.stats_metric_expense),
                StatsMetric.INCOME to stringResource(R.string.stats_metric_income),
            ),
            selected = metric,
            onSelect = onSelectMetric,
        )
    }
}

@Composable
private fun PeriodBar(
    period: StatsPeriod,
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    onSelectDimension: (StatsDimension) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    val dimensionSwitch = @Composable {
        SegmentedSwitch(
            options = listOf(
                StatsDimension.MONTH to stringResource(R.string.stats_dimension_month),
                StatsDimension.YEAR to stringResource(R.string.stats_dimension_year),
            ),
            selected = period.dimension,
            onSelect = onSelectDimension,
        )
    }
    val periodLabel = @Composable { modifier: Modifier ->
        Text(
            text = period.label(),
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 1,
            autoSize = PeriodLabelAutoSize,
            modifier = modifier,
        )
    }
    val prevArrow = @Composable {
        PeriodArrow(
            icon = "chev-left",
            description = stringResource(R.string.stats_prev_period),
            enabled = canGoPrevious,
            onClick = onPrev,
        )
    }
    val nextArrow = @Composable {
        PeriodArrow(
            icon = "chev-right",
            description = stringResource(R.string.stats_next_period),
            enabled = canGoNext,
            onClick = onNext,
        )
    }
    if (largeFont) {
        // 大字体：维度切换与期间浏览拆成两行，保证日期完整显示不截断
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
        ) {
            dimensionSwitch()
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                prevArrow()
                periodLabel(Modifier.weight(1f).padding(horizontal = 2.dp))
                nextArrow()
            }
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            dimensionSwitch()
            Spacer(Modifier.width(4.dp))
            prevArrow()
            periodLabel(Modifier.weight(1f).padding(horizontal = 2.dp))
            nextArrow()
        }
    }
}

@Composable
private fun PeriodArrow(
    icon: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(48.dp),
    ) {
        Icon(
            imageVector = QingciIcons.of(icon),
            contentDescription = description,
            tint = if (enabled) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
            },
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * 小号分段切换（支出 / 收入、月度 / 年度）：选中项浮起为 surface 底 + 主色文字。
 * 每项触摸目标 ≥ 48×48dp（方案 7.2）；随字体放大自动变宽变高，文字不截断；
 * 暴露 Tab 角色与选中语义，供 TalkBack 读出「已选中」。
 */
@Composable
private fun <T> SegmentedSwitch(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(11.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .clickable(role = Role.Tab) { onSelect(value) }
                    .semantics { this.selected = isSelected }
                    .padding(3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.surface else Color.Transparent,
                        )
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatsCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        content = content,
    )
}

// ---------------- 总览 ----------------

@Composable
private fun OverviewCard(state: StatsUiState) {
    val summary = state.summary
    val isMonth = state.period.dimension == StatsDimension.MONTH
    val prefix = stringResource(
        if (isMonth) R.string.stats_period_prefix_month else R.string.stats_period_prefix_year,
    )
    val metricLabel = stringResource(
        if (state.metric == StatsMetric.EXPENSE) R.string.stats_metric_expense else R.string.stats_metric_income,
    )
    val totalLabel = stringResource(
        R.string.stats_total_label,
        prefix,
        stringResource(
            if (state.metric == StatsMetric.EXPENSE) R.string.stats_total_expense else R.string.stats_total_income,
        ),
    )
    val footnote = stringResource(
        if (state.metric == StatsMetric.EXPENSE) R.string.stats_footnote_expense else R.string.stats_footnote_income,
    )
    val semantic = MaterialTheme.semanticColors
    val isDark = LocalQingciPalette.current.isDark

    StatsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (summary.canDrawDonut) {
                DonutChart(
                    categories = summary.categories,
                    metricLabel = metricLabel,
                    modifier = Modifier.size(132.dp),
                )
            } else {
                NoDonutPlaceholder(modifier = Modifier.size(132.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = totalLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = Money.format(summary.total),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    autoSize = OverviewAmountAutoSize,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.stats_count_categories, summary.count, summary.categoryCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                summary.topPositive?.let { top ->
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    adaptiveCustomColor(
                                        parseHexColor(top.color, fallbackCategoryColor(0)),
                                        isDark,
                                    ),
                                ),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = stringResource(
                                R.string.stats_top_category,
                                top.name,
                                stringResource(
                                    R.string.stats_percent_int,
                                    (top.share * 100f).roundToInt(),
                                ),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        if (state.metric == StatsMetric.EXPENSE && summary.total <= 0) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.stats_no_donut_hint),
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                color = semantic.warning,
            )
        }
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
        )
        Spacer(Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            SummaryStat(
                label = stringResource(R.string.stats_summary_expense),
                value = Money.format(summary.totals.expense),
                valueColor = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            SummaryStat(
                label = stringResource(R.string.stats_summary_income),
                value = Money.format(summary.totals.income),
                valueColor = semantic.income,
                modifier = Modifier.weight(1f),
            )
            SummaryStat(
                label = stringResource(R.string.stats_summary_balance),
                value = Money.format(summary.totals.balance),
                valueColor = if (summary.totals.balance < 0) {
                    semantic.danger
                } else {
                    MaterialTheme.colorScheme.onBackground
                },
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = footnote,
            style = MaterialTheme.typography.labelSmall,
            color = semantic.textTertiary,
        )
    }
}

@Composable
private fun SummaryStat(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = valueColor,
            maxLines = 1,
            autoSize = SummaryAmountAutoSize,
        )
    }
}

@Composable
private fun NoDonutPlaceholder(modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = QingciIcons.of("pie"),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.stats_no_donut_title),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

// ---------------- 环形图 ----------------

private const val DONUT_INNER_RATIO = 0.62f

private data class DonutSlice(
    val category: StatsCategoryTotal,
    val color: Color,
    val start: Float,
    val sweep: Float,
)

/** 无颜色分类的补色：按索引做 HSL 色相旋转（方案 6.7）。 */
private fun fallbackCategoryColor(index: Int): Color =
    Color.hsl(hue = ((index * 47 + 210) % 360).toFloat(), saturation = 0.52f, lightness = 0.55f)

@Composable
private fun DonutChart(
    categories: List<StatsCategoryTotal>,
    metricLabel: String,
    modifier: Modifier = Modifier,
) {
    val resources = LocalResources.current
    val isDark = LocalQingciPalette.current.isDark
    val slices = remember(categories, isDark) {
        var acc = 0f
        categories.mapIndexedNotNull { index, item ->
            if (item.amount <= 0 || item.share <= 0f) return@mapIndexedNotNull null
            val sweep = minOf(item.share, 1f - acc)
            if (sweep <= 0f) return@mapIndexedNotNull null
            val color = adaptiveCustomColor(
                parseHexColor(item.color, fallbackCategoryColor(index)),
                isDark,
            )
            DonutSlice(category = item, color = color, start = acc, sweep = sweep).also { acc += sweep }
        }
    }
    var selected by remember(slices) { mutableStateOf<Int?>(null) }

    // 无障碍文字替代（方案 9.4）：列出前 5 个分类及占比，超出时注明总数；高亮切换后同步更新
    val topSegments = StatsA11y.topSegments(categories)
    val joined = topSegments.joinToString("，") {
        "${it.name} ${resources.getString(R.string.stats_percent_decimal, it.sharePercent)}"
    }
    val spokenTotal = StatsA11y.positiveCount(categories)
    val listed = when {
        joined.isEmpty() -> ""
        spokenTotal > topSegments.size -> resources.getString(R.string.stats_a11y_donut_more, joined, spokenTotal)
        else -> joined
    }
    val baseDescription = resources.getString(R.string.stats_a11y_donut, metricLabel, spokenTotal, listed)
    val selectedSlice = selected?.let { slices.getOrNull(it) }
    val description = if (selectedSlice != null) {
        baseDescription + resources.getString(
            R.string.stats_a11y_donut_selected,
            selectedSlice.category.name,
            resources.getString(R.string.stats_percent_decimal, selectedSlice.category.share * 100f),
        )
    } else {
        baseDescription
    }
    val switchLabel = stringResource(R.string.stats_a11y_switch_slice)

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .semantics {
                    contentDescription = description
                    // 高亮切换后由 TalkBack 自动播报新描述
                    liveRegion = LiveRegionMode.Polite
                    if (slices.isNotEmpty()) {
                        // TalkBack 用户双击环形图依次切换高亮分类（与点按扇区等效）
                        onClick(label = switchLabel) {
                            selected = ((selected ?: -1) + 1) % slices.size
                            true
                        }
                    }
                }
                .pointerInput(slices) {
                    detectTapGestures { offset ->
                        if (slices.isEmpty()) return@detectTapGestures
                        val centerX = size.width / 2f
                        val centerY = size.height / 2f
                        val dx = offset.x - centerX
                        val dy = offset.y - centerY
                        val dist = hypot(dx, dy)
                        val outer = minOf(size.width, size.height) / 2f
                        val inner = outer * DONUT_INNER_RATIO - 8.dp.toPx()
                        if (dist < inner || dist > outer + 8.dp.toPx()) {
                            selected = null
                            return@detectTapGestures
                        }
                        // 以 12 点方向为 0、顺时针的 0..1 比例
                        val angle = ((Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())) + 90.0 + 360.0) % 360.0) / 360.0
                        val hit = slices.indexOfFirst { angle >= it.start && angle < it.start + it.sweep }
                        selected = if (hit >= 0) (if (selected == hit) null else hit) else null
                    }
                },
        ) {
            if (slices.isEmpty()) return@Canvas
            val outerR = size.minDimension / 2f - 4.dp.toPx()
            val innerR = outerR * DONUT_INNER_RATIO
            val normalStroke = outerR - innerR
            val midR = (outerR + innerR) / 2f
            val gapDeg = if (slices.size > 1) 1.4f else 0f
            slices.forEachIndexed { index, slice ->
                val isSelected = selected == index
                val alpha = when {
                    selected == null -> 1f
                    isSelected -> 1f
                    else -> 0.32f
                }
                val stroke = if (isSelected) normalStroke + 5.dp.toPx() else normalStroke
                drawArc(
                    color = slice.color.copy(alpha = alpha),
                    startAngle = -90f + slice.start * 360f + gapDeg / 2f,
                    sweepAngle = (slice.sweep * 360f - gapDeg).coerceAtLeast(0.8f),
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Butt),
                    topLeft = Offset(size.width / 2f - midR, size.height / 2f - midR),
                    size = Size(midR * 2f, midR * 2f),
                )
            }
        }
        val focusIndex = (selected ?: 0).coerceIn(0, (slices.size - 1).coerceAtLeast(0))
        val focus = slices.getOrNull(focusIndex)
        if (focus != null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                // 中心分类名与占比已包含在环形图的 contentDescription 中，避免 TalkBack 重复朗读
                modifier = Modifier
                    .width(76.dp)
                    .clearAndSetSemantics { },
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(focus.color),
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    text = focus.category.name,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    autoSize = SmallLabelAutoSize,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    text = stringResource(
                        R.string.stats_percent_decimal,
                        focus.category.share * 100f,
                    ),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    autoSize = DonutPercentAutoSize,
                )
            }
        }
    }
}

// ---------------- 分类排行 ----------------

@Composable
private fun RankCard(
    state: StatsUiState,
    onDrill: (StatsDrillTarget) -> Unit,
) {
    val summary = state.summary
    val semantic = MaterialTheme.semanticColors
    val isDark = LocalQingciPalette.current.isDark
    StatsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.stats_rank_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(
                    if (state.metric == StatsMetric.EXPENSE) R.string.stats_rank_sub_expense else R.string.stats_rank_sub_income,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                maxLines = 2,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        Spacer(Modifier.height(4.dp))
        summary.categories.forEachIndexed { index, item ->
            val color = adaptiveCustomColor(
                parseHexColor(item.color, fallbackCategoryColor(index)),
                isDark,
            )
            RankRow(
                item = item,
                color = color,
                amountColor = if (item.amount < 0) semantic.danger else MaterialTheme.colorScheme.onBackground,
                onClick = {
                    onDrill(StatsDrillTargets.category(state.period, item, state.metric))
                },
            )
        }
    }
}

@Composable
private fun RankRow(
    item: StatsCategoryTotal,
    color: Color,
    amountColor: Color,
    onClick: () -> Unit,
) {
    val tertiary = MaterialTheme.semanticColors.textTertiary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(color.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = QingciIcons.of(item.icon),
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = Money.format(item.amount),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = amountColor,
                    maxLines = 1,
                    autoSize = RankAmountAutoSize,
                    modifier = Modifier.widthIn(max = 132.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    if (item.amount > 0 && item.share > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(item.share.coerceIn(0f, 1f).coerceAtLeast(0.02f))
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(3.dp))
                                .background(color),
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.stats_percent_decimal, item.share * 100f),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = tertiary,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    autoSize = SmallLabelAutoSize,
                    modifier = Modifier.widthIn(min = 46.dp, max = 72.dp),
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(
                    R.string.stats_rank_count_avg,
                    item.count,
                    Money.format(item.average),
                ),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = tertiary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ---------------- 趋势 ----------------

@Composable
private fun TrendCard(
    state: StatsUiState,
    onDrill: (StatsDrillTarget) -> Unit,
) {
    val summary = state.summary
    val isMonth = state.period.dimension == StatsDimension.MONTH
    val tertiary = MaterialTheme.semanticColors.textTertiary
    val todayDate = remember(state.today) { LocalDate.ofEpochDay(state.today) }
    val highlightIndex = remember(state.isCurrentPeriod, state.period, todayDate, summary.buckets.size) {
        when {
            !state.isCurrentPeriod -> -1
            isMonth -> todayDate.dayOfMonth - 1
            else -> todayDate.monthValue - 1
        }.takeIf { it in summary.buckets.indices } ?: -1
    }
    val title = stringResource(
        when {
            isMonth && state.metric == StatsMetric.EXPENSE -> R.string.stats_trend_title_month_expense
            isMonth && state.metric == StatsMetric.INCOME -> R.string.stats_trend_title_month_income
            state.metric == StatsMetric.EXPENSE -> R.string.stats_trend_title_year_expense
            else -> R.string.stats_trend_title_year_income
        },
    )
    val periodShort = if (isMonth) {
        stringResource(R.string.stats_axis_month, state.period.month.monthValue)
    } else {
        stringResource(R.string.stats_year_short, state.period.year)
    }
    val subLabel = stringResource(
        when {
            isMonth && state.metric == StatsMetric.EXPENSE -> R.string.stats_trend_sub_day_expense
            isMonth && state.metric == StatsMetric.INCOME -> R.string.stats_trend_sub_day_income
            state.metric == StatsMetric.EXPENSE -> R.string.stats_trend_sub_month_expense
            else -> R.string.stats_trend_sub_month_income
        },
    )
    val tip = when {
        isMonth && highlightIndex >= 0 -> stringResource(
            R.string.stats_trend_tip_month_today,
            stringResource(R.string.stats_today_date, todayDate.monthValue, todayDate.dayOfMonth),
        )
        isMonth -> stringResource(R.string.stats_trend_tip_month)
        highlightIndex >= 0 -> stringResource(
            R.string.stats_trend_tip_year_today,
            stringResource(R.string.stats_axis_month, todayDate.monthValue),
        )
        else -> stringResource(R.string.stats_trend_tip_year)
    }
    val resources = LocalResources.current
    val peakIndex = StatsA11y.peakBucketIndex(summary.buckets)
    val peakLabel = if (peakIndex >= 0) {
        if (isMonth) {
            resources.getString(R.string.stats_today_date, state.period.month.monthValue, peakIndex + 1)
        } else {
            resources.getString(R.string.stats_axis_month, peakIndex + 1)
        }
    } else {
        ""
    }
    val trendDescription = if (peakIndex >= 0) {
        resources.getString(
            R.string.stats_a11y_trend,
            title,
            StatsA11y.activeBucketCount(summary.buckets),
            Money.format(summary.buckets.sumOf { it.amount }),
            peakLabel,
            Money.format(summary.buckets[peakIndex].amount),
        )
    } else {
        resources.getString(R.string.stats_a11y_trend_empty, title)
    }
    val drillBucket: (Int) -> Unit = { index ->
        if (isMonth) {
            onDrill(StatsDrillTargets.day(state.period, index, state.metric, state.today))
        } else {
            onDrill(StatsDrillTargets.month(state.period, index, state.metric))
        }
    }

    StatsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.stats_trend_sub, periodShort, subLabel),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                maxLines = 2,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        Spacer(Modifier.height(12.dp))
        TrendBars(
            buckets = summary.buckets,
            highlightIndex = highlightIndex,
            description = trendDescription,
            actionLabel = if (peakIndex >= 0) {
                stringResource(R.string.stats_a11y_view_peak, peakLabel)
            } else {
                null
            },
            onAccessibilityClick = if (peakIndex >= 0) ({ drillBucket(peakIndex) }) else null,
            onBucketClick = drillBucket,
        )
        Spacer(Modifier.height(6.dp))
        TrendAxis(isMonth = isMonth, count = summary.buckets.size)
        Spacer(Modifier.height(8.dp))
        Text(
            text = tip,
            style = MaterialTheme.typography.labelSmall.copy(lineHeight = 16.sp),
            color = tertiary,
        )
    }
}

@Composable
private fun TrendBars(
    buckets: List<StatsBucket>,
    highlightIndex: Int,
    description: String,
    actionLabel: String?,
    onAccessibilityClick: (() -> Unit)?,
    onBucketClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val warning = MaterialTheme.semanticColors.warning
    val currentOnBucketClick by rememberUpdatedState(onBucketClick)
    val currentBuckets by rememberUpdatedState(buckets)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(96.dp)
            .semantics {
                contentDescription = description
                // TalkBack 双击直接查看最高柱对应区间的流水（与点按柱体等效）
                if (onAccessibilityClick != null && actionLabel != null) {
                    onClick(label = actionLabel) {
                        onAccessibilityClick()
                        true
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val list = currentBuckets
                    if (list.isEmpty()) return@detectTapGestures
                    val slot = size.width.toFloat() / list.size
                    val index = (offset.x / slot).toInt().coerceIn(0, list.size - 1)
                    currentOnBucketClick(index)
                }
            },
    ) {
        if (buckets.isEmpty()) return@Canvas
        val slot = size.width / buckets.size
        val barWidth = (slot * 0.58f)
            .coerceAtMost(18.dp.toPx())
            .coerceAtLeast(3.dp.toPx())
        val maxValue = buckets.maxOf { it.amount }.coerceAtLeast(1L)
        val usable = size.height - 8.dp.toPx()
        val stub = 3.dp.toPx()
        buckets.forEachIndexed { index, bucket ->
            val value = bucket.amount.coerceAtLeast(0L)
            val barHeight = if (value > 0L) {
                (value.toFloat() / maxValue.toFloat() * usable).coerceAtLeast(7.dp.toPx())
            } else {
                stub
            }
            val color = when {
                value <= 0L -> primary.copy(alpha = 0.22f)
                index == highlightIndex -> warning
                else -> primary
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(index * slot + (slot - barWidth) / 2f, size.height - barHeight),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(
                    minOf(barWidth / 2f, 3.dp.toPx()),
                    minOf(barWidth / 2f, 3.dp.toPx()),
                ),
            )
        }
    }
}

@Composable
private fun TrendAxis(isMonth: Boolean, count: Int) {
    val labels = remember(isMonth, count) {
        if (isMonth) {
            listOf(1, (count / 3.0).roundToInt(), (count * 2 / 3.0).roundToInt(), count)
                .filter { it in 1..count }
                .distinct()
                .sorted()
        } else {
            listOf(1, 4, 7, 10, 12)
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { index, value ->
            val align = when (index) {
                0 -> TextAlign.Start
                labels.lastIndex -> TextAlign.End
                else -> TextAlign.Center
            }
            Text(
                text = stringResource(
                    if (isMonth) R.string.stats_axis_day else R.string.stats_axis_month,
                    value,
                ),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.semanticColors.textTertiary,
                textAlign = align,
                maxLines = 1,
                autoSize = AxisLabelAutoSize,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

// ---------------- 空状态 ----------------

@Composable
private fun EmptyStats(
    state: StatsUiState,
    onAddClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val prefix = stringResource(
        if (state.period.dimension == StatsDimension.MONTH) {
            R.string.stats_period_prefix_month
        } else {
            R.string.stats_period_prefix_year
        },
    )
    val metricLabel = stringResource(
        if (state.metric == StatsMetric.EXPENSE) R.string.stats_metric_expense else R.string.stats_metric_income,
    )
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(92.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = QingciIcons.of("chart"),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(38.dp),
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = stringResource(R.string.stats_empty_title, prefix, metricLabel),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (state.isCurrentPeriod) {
                stringResource(R.string.stats_empty_sub_current)
            } else {
                stringResource(R.string.stats_empty_sub_past, metricLabel)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        if (state.isCurrentPeriod) {
            Spacer(Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable(role = Role.Button, onClick = onAddClick)
                    .padding(horizontal = 22.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.stats_empty_add),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onPrimary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

// ---------------- 预览 ----------------

@Preview(name = "统计 · 月度支出", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun StatsPreview() {
    val today = LocalDate.of(2026, 12, 25)
    val month = YearMonth.of(2026, 12)
    val period = StatsPeriod(StatsDimension.MONTH, month)
    val summary = StatsCalculator.compute(
        period = period,
        metric = StatsMetric.EXPENSE,
        days = listOf(
            StatsDayAmount(today.toEpochDay() - 2, 8200, 0, 2, 0),
            StatsDayAmount(today.toEpochDay() - 1, 36500, 0, 1, 0),
            StatsDayAmount(today.toEpochDay(), 127800, 0, 4, 0),
        ),
        categoryAmounts = listOf(
            StatsCategoryAmount(1, 127800, 0, 4, 0),
            StatsCategoryAmount(2, 36500, 0, 1, 0),
            StatsCategoryAmount(3, 8200, 0, 2, 0),
        ),
        categories = mapOf(
            1L to StatsCategoryMeta(1, "餐饮", "food", "#C2603F"),
            2L to StatsCategoryMeta(2, "交通", "bus", "#2F6FD0"),
            3L to StatsCategoryMeta(3, "购物", "basket", "#7B5EA7"),
        ),
    )
    QingciTheme {
        Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            StatsTopBar(metric = StatsMetric.EXPENSE, onBack = {}, onSelectMetric = {})
            PeriodBar(
                period = period,
                canGoPrevious = true,
                canGoNext = false,
                onSelectDimension = {},
                onPrev = {},
                onNext = {},
            )
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    OverviewCard(
                        state = StatsUiState(
                            loading = false,
                            period = period,
                            metric = StatsMetric.EXPENSE,
                            today = today.toEpochDay(),
                            isCurrentPeriod = true,
                            canGoPrevious = true,
                            canGoNext = false,
                            summary = summary,
                        ),
                    )
                }
                item {
                    RankCard(
                        state = StatsUiState(
                            loading = false,
                            period = period,
                            metric = StatsMetric.EXPENSE,
                            today = today.toEpochDay(),
                            summary = summary,
                        ),
                        onDrill = {},
                    )
                }
                item {
                    TrendCard(
                        state = StatsUiState(
                            loading = false,
                            period = period,
                            metric = StatsMetric.EXPENSE,
                            today = today.toEpochDay(),
                            isCurrentPeriod = true,
                            summary = summary,
                        ),
                        onDrill = {},
                    )
                }
            }
        }
    }
}
