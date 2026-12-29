package com.iwip.qingci.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import com.iwip.qingci.core.security.DbKeyProtector
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.DatabaseRekeyer
import com.iwip.qingci.data.db.DatabaseUnavailableException
import com.iwip.qingci.data.db.dao.AccountDao
import com.iwip.qingci.data.db.dao.BudgetDao
import com.iwip.qingci.data.db.dao.CategoryDao
import com.iwip.qingci.data.db.dao.LedgerDao
import com.iwip.qingci.data.db.dao.RecurringRuleDao
import com.iwip.qingci.data.db.dao.TxnDao
import com.iwip.qingci.data.db.dao.VoiceAliasDao
import com.iwip.qingci.data.security.DatabaseCrypto
import com.iwip.qingci.data.security.KeystoreDbKeyProtector
import com.iwip.qingci.domain.model.DbCryptoMode
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Qualifier
import javax.inject.Singleton

/** 应用级协程作用域（与进程同生命周期，用于启动时的种子写入、周期补记等）。 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    @Singleton
    fun provideSettingsDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        context.settingsDataStore

    @Provides
    @Singleton
    fun provideDbKeyProtector(impl: KeystoreDbKeyProtector): DbKeyProtector = impl

    /**
     * Room 数据库（方案 6.13）：由 [DatabaseCrypto] 决定明文或 SQLCipher 加密（`SupportOpenHelperFactory`）。
     * - 加密但密钥不可用时抛 [DatabaseUnavailableException]，由调用方（启动引导 / 后台任务）按不可恢复处理；
     * - 加密开关切换后需要退出进程重启：[com.iwip.qingci.data.security.DatabaseEncryptionManager] 只登记待收尾标记，
     *   下次启动由 [DatabaseCrypto.ensurePrepared] 在打开数据库之前完成导出、校验与文件替换，再按新状态打开。
     */
    @Provides
    @Singleton
    fun provideAppDatabase(
        @ApplicationContext context: Context,
        databaseCrypto: DatabaseCrypto,
    ): AppDatabase {
        val mode = databaseCrypto.ensurePrepared()
        if (mode == DbCryptoMode.UNRECOVERABLE) throw DatabaseUnavailableException()
        val builder = Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME)
            .addCallback(AppDatabase.CALLBACK)
        val passphrase = databaseCrypto.passphraseOrNull()
        if (mode == DbCryptoMode.ENCRYPTED && passphrase != null) {
            DatabaseRekeyer.ensureLoaded()
            builder.openHelperFactory(SupportOpenHelperFactory(passphrase.toByteArray(Charsets.UTF_8)))
        }
        return builder.build()
    }

    @Provides
    fun provideLedgerDao(db: AppDatabase): LedgerDao = db.ledgerDao()

    @Provides
    fun provideAccountDao(db: AppDatabase): AccountDao = db.accountDao()

    @Provides
    fun provideCategoryDao(db: AppDatabase): CategoryDao = db.categoryDao()

    @Provides
    fun provideTxnDao(db: AppDatabase): TxnDao = db.txnDao()

    @Provides
    fun provideBudgetDao(db: AppDatabase): BudgetDao = db.budgetDao()

    @Provides
    fun provideRecurringRuleDao(db: AppDatabase): RecurringRuleDao = db.recurringRuleDao()

    @Provides
    fun provideVoiceAliasDao(db: AppDatabase): VoiceAliasDao = db.voiceAliasDao()
}
