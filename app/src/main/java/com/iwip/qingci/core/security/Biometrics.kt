package com.iwip.qingci.core.security

import android.content.Context
import androidx.biometric.BiometricManager

/** 设备生物识别可用性（应用锁，方案 6.13）：已录入指纹 / 面容等生物识别即视为可用（弱生物识别即可）。 */
object Biometrics {
    val authenticators: Int = BiometricManager.Authenticators.BIOMETRIC_WEAK

    fun isAvailable(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
}
