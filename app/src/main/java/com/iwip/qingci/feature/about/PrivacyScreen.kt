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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iwip.qingci.R

/** 完整的离线与隐私说明（方案 6.15 / 9.2 / 9.5 / 9.6 / 13.3），从关于页进入，可反复查看。 */
@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    val sections = listOf(
        R.string.privacy_section_offline to R.string.privacy_offline_body,
        R.string.privacy_section_storage to R.string.privacy_storage_body,
        R.string.privacy_section_permissions to R.string.privacy_permissions_body,
        R.string.privacy_section_voice to R.string.privacy_voice_body,
        R.string.privacy_section_backup to R.string.privacy_backup_body,
    )
    Scaffold(
        topBar = { AboutTopBar(title = stringResource(R.string.privacy_title), onBack = onBack) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            sections.forEach { (titleRes, bodyRes) ->
                AboutSectionLabel(stringResource(titleRes))
                AboutCard {
                    Text(
                        text = stringResource(bodyRes),
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                }
                Spacer(Modifier.height(14.dp))
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}
