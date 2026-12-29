package com.iwip.qingci.data.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.iwip.qingci.core.security.DbKeyProtectionException
import com.iwip.qingci.core.security.DbKeyProtector
import com.iwip.qingci.domain.model.DbKeyEnvelope
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 基于 Android Keystore 的数据库密钥保护（方案 6.13）：
 * - Keystore 中保存一把不可导出的 AES-256-GCM 密钥（别名 [ALIAS]），无需用户认证即可使用（应用锁另行门禁）；
 * - [wrap] 用该密钥加密 32 字节数据库密钥，记录格式见 [DbKeyEnvelope]（`v1:base64(iv):base64(密文)`）；
 * - [unwrap] 只读取已存在的 Keystore 密钥，密钥缺失、记录被篡改或换了设备（Keystore 不随系统迁移）都会失败，
 *   由调用方按「加密库但密钥不可用」进入恢复流程（只提供清空全部数据）。
 * 密钥本体与解封后的明文密钥只存在于内存，不落盘、不进日志、不进备份。
 */
@Singleton
class KeystoreDbKeyProtector @Inject constructor() : DbKeyProtector {

    override fun wrap(key: ByteArray): String {
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey(create = true))
            val ciphertext = cipher.doFinal(key)
            return DbKeyEnvelope.encode(cipher.iv, ciphertext)
        } catch (e: Exception) {
            throw DbKeyProtectionException("数据库密钥封装失败", e)
        }
    }

    override fun unwrap(blob: String): ByteArray {
        val decoded = DbKeyEnvelope.decode(blob)
            ?: throw DbKeyProtectionException("数据库密钥记录格式无效")
        val secret = secretKey(create = false)
            ?: throw DbKeyProtectionException("Keystore 中不存在数据库密钥")
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(TAG_BITS, decoded.iv))
            return cipher.doFinal(decoded.ciphertext)
        } catch (e: Exception) {
            throw DbKeyProtectionException("数据库密钥解封失败", e)
        }
    }

    /** 取 Keystore 密钥；[create] 为 true 且不存在时新建（AES-256-GCM、随机 IV）。 */
    private fun secretKey(create: Boolean): SecretKey? {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        if (!create) return null
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "qingci_db_key_wrap"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
    }
}
