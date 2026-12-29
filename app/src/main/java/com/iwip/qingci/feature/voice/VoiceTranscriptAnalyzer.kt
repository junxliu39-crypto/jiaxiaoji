package com.iwip.qingci.feature.voice

import com.iwip.qingci.data.db.dao.AccountDao
import com.iwip.qingci.data.db.dao.CategoryDao
import com.iwip.qingci.data.db.dao.VoiceAliasDao
import com.iwip.qingci.data.prefs.SettingsRepository
import com.iwip.qingci.data.repository.CurrentLedgerRepository
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.VoiceAccountRef
import com.iwip.qingci.domain.model.VoiceAliasRef
import com.iwip.qingci.domain.model.VoiceCategoryRef
import com.iwip.qingci.domain.model.VoiceCommandParser
import com.iwip.qingci.domain.model.VoiceDraft
import com.iwip.qingci.domain.model.VoiceParseContext
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 语音转写文本 → 本地规则草稿（方案 6.14.3）：读取当前账本未归档账户、未归档分类与个人别名，
 * 组装 [VoiceParseContext] 后交给 [VoiceCommandParser]。纯本地、不写库。
 * 首页「语音记账」与分析、记一笔页预填共用同一份口径。
 */
@Singleton
class VoiceTranscriptAnalyzer @Inject constructor(
    private val ledgerRepository: CurrentLedgerRepository,
    private val categoryDao: CategoryDao,
    private val voiceAliasDao: VoiceAliasDao,
    private val accountDao: AccountDao,
    private val settingsRepository: SettingsRepository,
) {
    suspend fun analyze(rawText: String, today: Long): VoiceDraft {
        val ledgerId = ledgerRepository.observeCurrent().filterNotNull().firstOrNull()?.id
        val categories = (categoryDao.getAllByType(CategoryType.EXPENSE) +
            categoryDao.getAllByType(CategoryType.INCOME))
            .filter { !it.archived }
        val aliases = voiceAliasDao.getAllRows()
        val accounts = if (ledgerId == null) emptyList() else accountDao.getActiveByLedger(ledgerId)
        val settings = runCatching { settingsRepository.settings.first() }.getOrNull()
        val context = VoiceParseContext(
            today = today,
            categories = categories.map { VoiceCategoryRef(it.id, it.name, it.type) },
            aliases = aliases.map { VoiceAliasRef(it.keyword, it.categoryId) },
            accounts = accounts.map { VoiceAccountRef(it.id, it.name, it.type) },
            lastAccountId = settings?.lastAccountId,
        )
        return VoiceCommandParser.parse(rawText, context)
    }
}
