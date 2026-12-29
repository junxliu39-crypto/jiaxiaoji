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
import com.iwip.qingci.BuildConfig
import com.iwip.qingci.R

/** 开源许可清单（方案 6.16 / 13.3）：按实际依赖与风味列示组件与许可，voice 风味另附模型 Apache-2.0 声明。 */
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = { AboutTopBar(title = stringResource(R.string.licenses_title), onBack = onBack) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.licenses_intro),
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Spacer(Modifier.height(16.dp))
            AboutSectionLabel(stringResource(R.string.licenses_section_runtime))
            AboutCard {
                LicenseRow(
                    name = stringResource(R.string.licenses_kotlin),
                    sub = stringResource(R.string.licenses_kotlin_sub),
                )
                AboutRowDivider()
                LicenseRow(
                    name = stringResource(R.string.licenses_androidx),
                    sub = stringResource(R.string.licenses_androidx_sub),
                )
                AboutRowDivider()
                LicenseRow(
                    name = stringResource(R.string.licenses_sqlcipher),
                    sub = stringResource(R.string.licenses_sqlcipher_sub),
                )
            }
            if (BuildConfig.FLAVOR == "voice") {
                Spacer(Modifier.height(16.dp))
                AboutSectionLabel(stringResource(R.string.licenses_section_voice))
                AboutCard {
                    LicenseRow(
                        name = stringResource(R.string.licenses_sherpa),
                        sub = stringResource(R.string.licenses_sherpa_sub),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.licenses_voice_note),
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun LicenseRow(name: String, sub: String) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 13.dp)) {
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = sub,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
