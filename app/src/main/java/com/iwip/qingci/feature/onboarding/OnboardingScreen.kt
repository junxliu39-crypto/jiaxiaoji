package com.iwip.qingci.feature.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.iwip.qingci.data.db.SeedData
import com.iwip.qingci.feature.onboarding.OnboardingViewModel.Companion.PAGE_ACCOUNTS
import com.iwip.qingci.feature.onboarding.OnboardingViewModel.Companion.PAGE_OPTIONS
import com.iwip.qingci.feature.onboarding.OnboardingViewModel.Companion.PAGE_PRIVACY

/**
 * 首次启动引导（方案 6.15）：
 * 1. 离线与隐私（不可跳过）——不申请网络权限、数据只存本机、卸载前导出备份；
 * 2. 确认初始数据——默认账本「日常账本」与 5 个默认账户，可取消勾选（至少保留 1 个）；
 * 3. 可选设置——备份提醒（默认开）；应用锁随 M3 安全模块开放，此处只做说明。
 * 完成时在单事务内写入账本 / 勾选账户 / 默认分类，并保存引导完成标记。
 */
@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) {
        viewModel.finished.collect { onFinished() }
    }
    BackHandler(enabled = state.page > PAGE_PRIVACY && !state.submitting) {
        viewModel.back()
    }

    QingciOnboardingContent(
        state = state,
        onNext = viewModel::next,
        onBack = viewModel::back,
        onToggleAccount = viewModel::toggleAccount,
        onBackupReminderChange = viewModel::setBackupReminder,
        onSkip = viewModel::skip,
        onFinish = viewModel::finish,
    )
}

@Composable
private fun QingciOnboardingContent(
    state: OnboardingUiState,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onToggleAccount: (Int) -> Unit,
    onBackupReminderChange: (Boolean) -> Unit,
    onSkip: () -> Unit,
    onFinish: () -> Unit,
) {
    val background = MaterialTheme.colorScheme.background
    val top = MaterialTheme.colorScheme.primaryContainer
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(0f to top, 0.55f to background, 1f to background)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 26.dp),
        ) {
            when (state.page) {
                PAGE_PRIVACY -> PrivacyPage(onNext = onNext)
                PAGE_ACCOUNTS -> AccountsPage(
                    selected = state.selectedAccounts,
                    submitting = state.submitting,
                    onBack = onBack,
                    onToggle = onToggleAccount,
                    onNext = onNext,
                    onSkip = onSkip,
                )
                PAGE_OPTIONS -> OptionsPage(
                    backupReminder = state.backupReminder,
                    submitting = state.submitting,
                    failed = state.failed,
                    canFinish = state.canProceedFromAccounts,
                    onBack = onBack,
                    onBackupReminderChange = onBackupReminderChange,
                    onFinish = onFinish,
                    onSkip = onSkip,
                )
            }
        }
    }
}

// ---------------- 第 1 页：离线与隐私 ----------------

@Composable
private fun PrivacyPage(onNext: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            CoinArt()
            Text(
                text = stringResource(R.string.onboarding_privacy_title),
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 21.sp, fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.onboarding_privacy_subtitle),
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(20.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PrivacyItem(icon = "wifi-off", text = stringResource(R.string.onboarding_privacy_item1))
                PrivacyItem(icon = "wallet", text = stringResource(R.string.onboarding_privacy_item2))
                PrivacyItem(icon = "lock", text = stringResource(R.string.onboarding_privacy_item3))
            }
            Spacer(Modifier.height(8.dp))
        }
        OnboardingDots(page = PAGE_PRIVACY)
        PrimaryActionButton(text = stringResource(R.string.onboarding_next), enabled = true, loading = false, onClick = onNext)
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun CoinArt() {
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(212.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(196.dp)) {
            val stroke = 2.dp.toPx()
            val dash = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))
            drawCircle(
                color = primary.copy(alpha = 0.20f),
                radius = size.minDimension / 2f - stroke,
                style = Stroke(width = stroke, pathEffect = dash),
            )
        }
        Canvas(modifier = Modifier.size(150.dp)) {
            val stroke = 2.dp.toPx()
            val dash = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))
            drawCircle(
                color = primary.copy(alpha = 0.42f),
                radius = size.minDimension / 2f - stroke,
                style = Stroke(width = stroke, pathEffect = dash),
            )
        }
        Box(
            modifier = Modifier
                .size(96.dp)
                .shadow(16.dp, CircleShape, spotColor = primary, ambientColor = primary)
                .clip(CircleShape)
                .background(primary),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "¥", fontSize = 40.sp, fontWeight = FontWeight.Bold, color = onPrimary)
        }
    }
}

@Composable
private fun PrivacyItem(icon: String, text: String) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = QingciIcons.of(icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
    }
}

// ---------------- 第 2 页：确认初始数据 ----------------

@Composable
private fun AccountsPage(
    selected: Set<Int>,
    submitting: Boolean,
    onBack: () -> Unit,
    onToggle: (Int) -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
) {
    val palette = LocalQingciPalette.current
    Column(modifier = Modifier.fillMaxSize()) {
        PageTopBar(onBack = onBack, enabled = !submitting)
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Text(
            text = stringResource(R.string.onboarding_accounts_title),
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp),
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.onboarding_accounts_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface),
        ) {
            SeedData.ACCOUNTS.forEachIndexed { index, seed ->
                val checked = index in selected
                val baseColor = parseHexColor(seed.color, MaterialTheme.colorScheme.primary)
                val tint = adaptiveCustomColor(baseColor, palette.isDark)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 58.dp)
                        .clickable(enabled = !submitting) { onToggle(index) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(tint.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = QingciIcons.of(seed.icon),
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = seed.name,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = seed.type.label,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    CheckMark(checked = checked)
                }
                if (index != SeedData.ACCOUNTS.lastIndex) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                        modifier = Modifier.padding(horizontal = 14.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.onboarding_accounts_note),
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        if (selected.isEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.onboarding_accounts_least_one),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
            Spacer(Modifier.height(10.dp))
        }
        OnboardingDots(page = PAGE_ACCOUNTS)
        PrimaryActionButton(
            text = stringResource(R.string.onboarding_next),
            enabled = selected.isNotEmpty() && !submitting,
            loading = false,
            onClick = onNext,
        )
        TextAction(text = stringResource(R.string.onboarding_skip), enabled = !submitting, onClick = onSkip)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun CheckMark(checked: Boolean) {
    val shape = RoundedCornerShape(7.dp)
    val modifier = Modifier
        .size(22.dp)
        .clip(shape)
        .then(
            if (checked) {
                Modifier.background(MaterialTheme.colorScheme.primary)
            } else {
                Modifier.border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            },
        )
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (checked) {
            Icon(
                imageVector = QingciIcons.of("check"),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

// ---------------- 第 3 页：可选设置 ----------------

@Composable
private fun OptionsPage(
    backupReminder: Boolean,
    submitting: Boolean,
    failed: Boolean,
    canFinish: Boolean,
    onBack: () -> Unit,
    onBackupReminderChange: (Boolean) -> Unit,
    onFinish: () -> Unit,
    onSkip: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        PageTopBar(onBack = onBack, enabled = !submitting)
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Text(
            text = stringResource(R.string.onboarding_options_title),
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp),
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.onboarding_options_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface),
        ) {
            OptionSwitchRow(
                icon = "bell",
                title = stringResource(R.string.onboarding_backup_title),
                subtitle = stringResource(R.string.onboarding_backup_subtitle),
                checked = backupReminder,
                enabled = !submitting,
                onCheckedChange = onBackupReminderChange,
            )
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                modifier = Modifier.padding(horizontal = 14.dp),
            )
            OptionSwitchRow(
                icon = "lock",
                title = stringResource(R.string.onboarding_applock_title),
                subtitle = stringResource(R.string.onboarding_applock_subtitle),
                checked = false,
                enabled = false,
                onCheckedChange = null,
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.padding(horizontal = 2.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = QingciIcons.of("shield"),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.onboarding_options_note),
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (failed) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.onboarding_failed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
            Spacer(Modifier.height(10.dp))
        }
        OnboardingDots(page = PAGE_OPTIONS)
        PrimaryActionButton(
            text = stringResource(if (submitting) R.string.onboarding_creating else R.string.onboarding_finish),
            enabled = canFinish && !submitting,
            loading = submitting,
            onClick = onFinish,
        )
        if (!submitting) {
            TextAction(text = stringResource(R.string.onboarding_skip), enabled = true, onClick = onSkip)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun OptionSwitchRow(
    icon: String,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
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
                tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = if (enabled) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                uncheckedBorderColor = MaterialTheme.colorScheme.outline,
            ),
        )
    }
}

// ---------------- 共用部件 ----------------

@Composable
private fun PageTopBar(onBack: () -> Unit, enabled: Boolean) {
    Box(modifier = Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.CenterStart) {
        IconButton(onClick = onBack, enabled = enabled) {
            Icon(
                imageVector = QingciIcons.of("chev-left"),
                contentDescription = stringResource(R.string.onboarding_back),
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(22.dp),
            )
        }
    }
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun OnboardingDots(page: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(3) { index ->
            val active = index == page
            Box(
                modifier = Modifier
                    .padding(horizontal = 3.dp)
                    .height(6.dp)
                    .width(if (active) 18.dp else 6.dp)
                    .clip(CircleShape)
                    .background(
                        if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    ),
            )
        }
    }
}

@Composable
private fun PrimaryActionButton(
    text: String,
    enabled: Boolean,
    loading: Boolean,
    onClick: () -> Unit,
) {
    val background = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .clickable(enabled = enabled, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.onPrimary,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

@Composable
private fun TextAction(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---------------- 预览 ----------------

@Preview(name = "引导 · 离线与隐私", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun OnboardingPrivacyPreview() {
    QingciTheme {
        QingciOnboardingContent(
            state = OnboardingUiState(page = PAGE_PRIVACY),
            onNext = {}, onBack = {}, onToggleAccount = {}, onBackupReminderChange = {}, onSkip = {}, onFinish = {},
        )
    }
}

@Preview(name = "引导 · 确认初始数据", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun OnboardingAccountsPreview() {
    QingciTheme {
        QingciOnboardingContent(
            state = OnboardingUiState(page = PAGE_ACCOUNTS),
            onNext = {}, onBack = {}, onToggleAccount = {}, onBackupReminderChange = {}, onSkip = {}, onFinish = {},
        )
    }
}

@Preview(name = "引导 · 可选设置", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun OnboardingOptionsPreview() {
    QingciTheme {
        QingciOnboardingContent(
            state = OnboardingUiState(page = PAGE_OPTIONS),
            onNext = {}, onBack = {}, onToggleAccount = {}, onBackupReminderChange = {}, onSkip = {}, onFinish = {},
        )
    }
}
