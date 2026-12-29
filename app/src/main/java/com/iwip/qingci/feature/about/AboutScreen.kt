package com.iwip.qingci.feature.about

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iwip.qingci.R
import com.iwip.qingci.domain.model.AboutRules
import com.iwip.qingci.domain.model.DbSizeReport
import com.iwip.qingci.domain.model.IntegrityOutcome

/**
 * 关于页（方案 6.16 / 9.3）：版本、离线与隐私说明入口、开源许可清单，
 * 以及连点版本号 [AboutRules.TAPS_TO_UNLOCK] 次解锁的本机数据库诊断入口（完整性检查 / 重建索引 / 体积统计）。
 * 诊断结果仅留在当前页面内存中，不导出、不进备份、不含账目明细。
 */
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    onPrivacyClick: () -> Unit,
    onLicensesClick: () -> Unit,
    viewModel: AboutViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is AboutEvent.Message -> snackbarHostState.showSnackbar(resources.getString(event.messageRes))
            }
        }
    }

    Scaffold(
        topBar = { AboutTopBar(title = stringResource(R.string.about_title), onBack = onBack) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            AboutSectionLabel(stringResource(R.string.settings_group_about))
            AboutCard {
                AboutRow(
                    icon = "info",
                    title = stringResource(R.string.about_version),
                    value = state.versionName,
                    onClick = { viewModel.onVersionTap() },
                )
                AboutRowDivider()
                AboutRow(
                    icon = "shield",
                    title = stringResource(R.string.about_privacy_row),
                    subtitle = stringResource(R.string.about_privacy_row_sub),
                    onClick = onPrivacyClick,
                )
                AboutRowDivider()
                AboutRow(
                    icon = "bookopen",
                    title = stringResource(R.string.about_licenses_row),
                    subtitle = stringResource(R.string.about_licenses_row_sub),
                    onClick = onLicensesClick,
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.settings_privacy_note),
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                modifier = Modifier.padding(horizontal = 4.dp),
            )

            if (state.diagnosticsUnlocked) {
                Spacer(Modifier.height(22.dp))
                AboutSectionLabel(stringResource(R.string.about_diag_group))
                AboutCard {
                    AboutRow(
                        icon = "check",
                        title = stringResource(R.string.about_diag_integrity),
                        subtitle = stringResource(R.string.about_diag_integrity_sub),
                        enabled = !state.busy,
                        onClick = viewModel::checkIntegrity,
                    )
                    AboutRowDivider()
                    AboutRow(
                        icon = "restore",
                        title = stringResource(R.string.about_diag_reindex),
                        subtitle = stringResource(R.string.about_diag_reindex_sub),
                        enabled = !state.busy,
                        onClick = viewModel::reindex,
                    )
                    AboutRowDivider()
                    AboutRow(
                        icon = "chart",
                        title = stringResource(R.string.about_diag_size),
                        subtitle = stringResource(R.string.about_diag_size_sub),
                        enabled = !state.busy,
                        onClick = viewModel::refreshSize,
                    )
                }
                if (state.integrity != null || state.sizeReport != null) {
                    Spacer(Modifier.height(12.dp))
                    AboutCard {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                            state.integrity?.let { IntegrityLine(it) }
                            state.sizeReport?.let { report ->
                                if (state.integrity != null) Spacer(Modifier.height(10.dp))
                                SizeLines(report)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun IntegrityLine(outcome: IntegrityOutcome) {
    val detail = when (outcome) {
        IntegrityOutcome.Ok -> stringResource(R.string.about_diag_result_integrity_ok)
        is IntegrityOutcome.Problem -> outcome.detail
        is IntegrityOutcome.Failed -> outcome.detail
    }
    Text(
        text = stringResource(R.string.about_diag_result_integrity, detail),
        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
        color = if (outcome == IntegrityOutcome.Ok) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.error
        },
    )
}

@Composable
private fun SizeLines(report: DbSizeReport) {
    val lines = listOf(
        stringResource(R.string.about_diag_result_total, AboutRules.formatBytes(report.totalBytes)),
        stringResource(R.string.about_diag_result_db, AboutRules.formatBytes(report.dbBytes)),
        stringResource(R.string.about_diag_result_sidecar, AboutRules.formatBytes(report.sidecarBytes)),
        stringResource(R.string.about_diag_result_temp, AboutRules.formatBytes(report.tempBytes)),
        stringResource(
            R.string.about_diag_result_receipts,
            AboutRules.formatBytes(report.receiptsBytes),
            report.receiptFiles,
        ),
        stringResource(R.string.about_diag_result_txns, report.txnCount),
    )
    Column {
        lines.forEach { line ->
            Text(
                text = line,
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
