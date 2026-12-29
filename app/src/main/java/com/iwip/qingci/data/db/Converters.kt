package com.iwip.qingci.data.db

import androidx.room.TypeConverter
import com.iwip.qingci.domain.model.AccountType
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.RecurrenceFreq
import com.iwip.qingci.domain.model.TxnType

/** 枚举 <-> TEXT（存小写 key，与 DDL 中的 CHECK / 查询条件字面量一致）。 */
class Converters {
    @TypeConverter
    fun fromAccountType(value: AccountType): String = value.key

    @TypeConverter
    fun toAccountType(value: String): AccountType = AccountType.fromKey(value)

    @TypeConverter
    fun fromCategoryType(value: CategoryType): String = value.key

    @TypeConverter
    fun toCategoryType(value: String): CategoryType = CategoryType.fromKey(value)

    @TypeConverter
    fun fromTxnType(value: TxnType): String = value.key

    @TypeConverter
    fun toTxnType(value: String): TxnType = TxnType.fromKey(value)

    @TypeConverter
    fun fromRecurrenceFreq(value: RecurrenceFreq): String = value.key

    @TypeConverter
    fun toRecurrenceFreq(value: String): RecurrenceFreq = RecurrenceFreq.fromKey(value)
}
