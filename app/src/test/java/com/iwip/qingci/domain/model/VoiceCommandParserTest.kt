package com.iwip.qingci.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * 语音语义解析器单测（方案 6.14.3 / 6.14.6）：
 * 覆盖金额（阿拉伯 / 中文 / 混合 / 表达式 / 无效 / 多金额）、类型（支出 / 收入 / 转账 / 退款）、
 * 日期（含未来收敛）、账户（显式提及 / 上次使用 / 转账两端）、分类（别名 → 精确 → 同义词 → 新建）、备注清洗与归一化。
 */
class VoiceCommandParserTest {

    private val today: Long = LocalDate.of(2026, 12, 28).toEpochDay() // 周一

    private fun context(
        categories: List<VoiceCategoryRef> = defaultCategories(),
        aliases: List<VoiceAliasRef> = emptyList(),
        accounts: List<VoiceAccountRef> = defaultAccounts(),
        lastAccountId: Long? = 2L,
    ) = VoiceParseContext(
        today = today,
        categories = categories,
        aliases = aliases,
        accounts = accounts,
        lastAccountId = lastAccountId,
    )

    private fun defaultAccounts() = listOf(
        VoiceAccountRef(1, "现金", AccountType.CASH),
        VoiceAccountRef(2, "微信钱包", AccountType.WALLET),
        VoiceAccountRef(3, "支付宝", AccountType.WALLET),
        VoiceAccountRef(4, "储蓄卡", AccountType.DEBIT),
        VoiceAccountRef(5, "信用卡", AccountType.CREDIT),
    )

    private fun defaultCategories(): List<VoiceCategoryRef> = listOf(
        VoiceCategoryRef(1, "餐饮", CategoryType.EXPENSE),
        VoiceCategoryRef(2, "交通", CategoryType.EXPENSE),
        VoiceCategoryRef(3, "购物", CategoryType.EXPENSE),
        VoiceCategoryRef(4, "日用", CategoryType.EXPENSE),
        VoiceCategoryRef(5, "住房", CategoryType.EXPENSE),
        VoiceCategoryRef(6, "水电", CategoryType.EXPENSE),
        VoiceCategoryRef(7, "通讯", CategoryType.EXPENSE),
        VoiceCategoryRef(8, "娱乐", CategoryType.EXPENSE),
        VoiceCategoryRef(9, "医疗", CategoryType.EXPENSE),
        VoiceCategoryRef(10, "学习", CategoryType.EXPENSE),
        VoiceCategoryRef(11, "人情", CategoryType.EXPENSE),
        VoiceCategoryRef(12, "旅行", CategoryType.EXPENSE),
        VoiceCategoryRef(13, "宠物", CategoryType.EXPENSE),
        VoiceCategoryRef(14, "其他", CategoryType.EXPENSE),
        VoiceCategoryRef(21, "工资", CategoryType.INCOME),
        VoiceCategoryRef(22, "奖金", CategoryType.INCOME),
        VoiceCategoryRef(23, "兼职", CategoryType.INCOME),
        VoiceCategoryRef(24, "投资", CategoryType.INCOME),
        VoiceCategoryRef(25, "礼金", CategoryType.INCOME),
        VoiceCategoryRef(26, "报销", CategoryType.INCOME),
        VoiceCategoryRef(27, "其他", CategoryType.INCOME),
    )

    // ---------------- 分类：新建 / 精确 / 别名 / 同义词 ----------------

    @Test
    fun buyVegetables_withoutCategory_createsNewTarget() {
        val draft = VoiceCommandParser.parse("买菜 5 元", context(categories = emptyList()))
        assertEquals(TxnType.EXPENSE, draft.type)
        assertEquals(500L, draft.amountCents)
        assertNull(draft.amountIssue)
        assertTrue(draft.ready)
        assertEquals(VoiceCategoryTarget.New("买菜", CategoryType.EXPENSE), draft.category)
        assertEquals("买菜", draft.keyword)
        assertEquals("买菜", draft.note)
        assertEquals(2L, draft.accountId)
        assertEquals("微信钱包", draft.accountName)
        assertEquals(today, draft.occurredOn)
        assertFalse(draft.dateAdjustedToToday)
        assertFalse(draft.fromExpression)
    }

    @Test
    fun buyVegetables_withExistingCategory_reusesIt() {
        val categories = defaultCategories() + VoiceCategoryRef(30, "买菜", CategoryType.EXPENSE)
        val draft = VoiceCommandParser.parse("买菜 5 元", context(categories = categories))
        assertEquals(VoiceCategoryTarget.Existing(30, "买菜", CategoryType.EXPENSE), draft.category)
    }

    @Test
    fun alias_takesPrecedenceOverExactName() {
        val categories = defaultCategories() + VoiceCategoryRef(30, "买菜", CategoryType.EXPENSE)
        val aliases = listOf(VoiceAliasRef("买菜", 1))
        val draft = VoiceCommandParser.parse("买菜 5 元", context(categories = categories, aliases = aliases))
        assertEquals(VoiceCategoryTarget.Existing(1, "餐饮", CategoryType.EXPENSE), draft.category)
    }

    @Test
    fun lunch_withoutDiningCategory_createsNewTarget() {
        val categories = defaultCategories().filter { it.name != "餐饮" }
        val draft = VoiceCommandParser.parse("午饭花了二十", context(categories = categories))
        assertEquals(TxnType.EXPENSE, draft.type)
        assertEquals(2000L, draft.amountCents)
        assertEquals(VoiceCategoryTarget.New("午饭", CategoryType.EXPENSE), draft.category)
        assertEquals("午饭", draft.note)
        assertEquals("午饭", draft.keyword)
    }

    @Test
    fun lunch_withDiningCategory_usesSynonymRuleAndNoteKeepsKeyword() {
        val draft = VoiceCommandParser.parse("午饭花了二十", context())
        assertEquals(2000L, draft.amountCents)
        assertEquals(VoiceCategoryTarget.Existing(1, "餐饮", CategoryType.EXPENSE), draft.category)
        assertEquals("午饭", draft.note)
        assertEquals("午饭", draft.keyword)
    }

    @Test
    fun synonymTargetMissing_doesNotForceMapping() {
        val categories = defaultCategories().filter { it.name != "交通" }
        val draft = VoiceCommandParser.parse("昨天打车 32 块 5", context(categories = categories))
        assertEquals(3250L, draft.amountCents)
        assertEquals(VoiceCategoryTarget.New("打车", CategoryType.EXPENSE), draft.category)
    }

    @Test
    fun nearDuplicateName_normalizesWhitespaceBeforeMatching() {
        val categories = defaultCategories() + VoiceCategoryRef(30, "买菜", CategoryType.EXPENSE)
        val draft = VoiceCommandParser.parse("买 菜 五 元", context(categories = categories))
        assertEquals(500L, draft.amountCents)
        assertEquals(VoiceCategoryTarget.Existing(30, "买菜", CategoryType.EXPENSE), draft.category)
    }

    // ---------------- 类型：收入 / 退款 / 转账 ----------------

    @Test
    fun salary_isIncome_withExistingSalaryCategory() {
        val draft = VoiceCommandParser.parse("发工资 8000", context())
        assertEquals(TxnType.INCOME, draft.type)
        assertEquals(800_000L, draft.amountCents)
        assertEquals(VoiceCategoryTarget.Existing(21, "工资", CategoryType.INCOME), draft.category)
        assertEquals("工资", draft.note)
        assertEquals("工资", draft.keyword)
    }

    @Test
    fun salary_withoutIncomeCategory_createsIncomeTypeNewTarget() {
        val categories = defaultCategories().filter { it.type == CategoryType.EXPENSE }
        val draft = VoiceCommandParser.parse("发工资 8000", context(categories = categories))
        assertEquals(TxnType.INCOME, draft.type)
        assertEquals(VoiceCategoryTarget.New("工资", CategoryType.INCOME), draft.category)
    }

    @Test
    fun receivedParcel_isExpense_notIncome() {
        val draft = VoiceCommandParser.parse("收到快递 20", context())
        assertEquals(TxnType.EXPENSE, draft.type)
        assertEquals(2000L, draft.amountCents)
    }

    @Test
    fun reimbursedTaxiFare_isExpense_notIncome() {
        val draft = VoiceCommandParser.parse("报销打车费 50", context())
        assertEquals(TxnType.EXPENSE, draft.type)
        assertEquals(5000L, draft.amountCents)
    }

    @Test
    fun reimbursementArrived_isIncome() {
        val draft = VoiceCommandParser.parse("报销到账 300", context())
        assertEquals(TxnType.INCOME, draft.type)
        assertEquals(30_000L, draft.amountCents)
        assertEquals(VoiceCategoryTarget.Existing(26, "报销", CategoryType.INCOME), draft.category)
        assertEquals("报销", draft.keyword)
    }

    @Test
    fun receivedRedPacket_isIncome_andMapsToGiftCategory() {
        val draft = VoiceCommandParser.parse("收到红包 100", context())
        assertEquals(TxnType.INCOME, draft.type)
        assertEquals(10_000L, draft.amountCents)
        assertEquals(VoiceCategoryTarget.Existing(25, "礼金", CategoryType.INCOME), draft.category)
        assertEquals("红包", draft.keyword)
    }

    @Test
    fun receivedTransfer_isIncome() {
        val draft = VoiceCommandParser.parse("收到转账 500", context())
        assertEquals(TxnType.INCOME, draft.type)
        assertEquals(50_000L, draft.amountCents)
    }

    @Test
    fun refundDifferentiated_takesPrecedenceOverIncome() {
        val draft = VoiceCommandParser.parse("退款到账 200", context())
        assertEquals(TxnType.REFUND, draft.type)
        assertEquals(20_000L, draft.amountCents)
        assertEquals(VoiceCategoryTarget.New("退款", CategoryType.EXPENSE), draft.category)
        assertEquals("退款", draft.keyword)
    }

    @Test
    fun refundShoes_removesRefundVerbsFromKeyword() {
        val draft = VoiceCommandParser.parse("买鞋退货退了 200", context())
        assertEquals(TxnType.REFUND, draft.type)
        assertEquals(20_000L, draft.amountCents)
        assertEquals(VoiceCategoryTarget.New("买鞋", CategoryType.EXPENSE), draft.category)
        assertEquals("买鞋", draft.note)
        assertEquals("买鞋", draft.keyword)
    }

    @Test
    fun taxiYesterday_usesTransportCategoryAndYesterdayDate() {
        val draft = VoiceCommandParser.parse("昨天打车 32 块 5", context())
        assertEquals(TxnType.EXPENSE, draft.type)
        assertEquals(3250L, draft.amountCents)
        assertEquals(today - 1, draft.occurredOn)
        assertFalse(draft.dateAdjustedToToday)
        assertEquals(VoiceCategoryTarget.Existing(2, "交通", CategoryType.EXPENSE), draft.category)
        assertEquals("打车", draft.note)
        assertEquals("打车", draft.keyword)
    }

    @Test
    fun wechatPhoneBill_usesWechatAccountAndCommunicationCategory() {
        val draft = VoiceCommandParser.parse("用微信付了话费 100", context())
        assertEquals(TxnType.EXPENSE, draft.type)
        assertEquals(10_000L, draft.amountCents)
        assertEquals(VoiceCategoryTarget.Existing(7, "通讯", CategoryType.EXPENSE), draft.category)
        assertEquals("话费", draft.note)
        assertEquals("话费", draft.keyword)
        assertEquals(2L, draft.accountId)
        assertEquals("微信钱包", draft.accountName)
    }

    @Test
    fun transfer_fromSavingsToAlipay_parsesBothAccounts() {
        val draft = VoiceCommandParser.parse("从储蓄卡转 500 到支付宝", context())
        assertEquals(TxnType.TRANSFER, draft.type)
        assertEquals(50_000L, draft.amountCents)
        assertNull(draft.category)
        assertEquals("", draft.keyword)
        assertEquals(4L, draft.accountId)
        assertEquals("储蓄卡", draft.accountName)
        assertEquals(3L, draft.toAccountId)
        assertEquals("支付宝", draft.toAccountName)
        assertEquals("", draft.note)
    }

    @Test
    fun transfer_toAlipayWithoutFrom_usesLastUsedAccount() {
        val draft = VoiceCommandParser.parse("转给支付宝 500", context())
        assertEquals(TxnType.TRANSFER, draft.type)
        assertEquals(2L, draft.accountId)
        assertEquals(3L, draft.toAccountId)
    }

    @Test
    fun creditCardRepayment_isTransfer_toCreditAccount() {
        val draft = VoiceCommandParser.parse("还信用卡 2000", context())
        assertEquals(TxnType.TRANSFER, draft.type)
        assertEquals(200_000L, draft.amountCents)
        assertEquals(2L, draft.accountId)
        assertEquals(5L, draft.toAccountId)
        assertEquals("信用卡", draft.toAccountName)
    }

    @Test
    fun withdrawFromAlipay_prefersDebitCardAsDestination() {
        val draft = VoiceCommandParser.parse("从支付宝提现 300", context())
        assertEquals(TxnType.TRANSFER, draft.type)
        assertEquals(3L, draft.accountId)
        assertEquals(4L, draft.toAccountId)
    }

    @Test
    fun onlyAmount_leavesCategoryEmpty() {
        val draft = VoiceCommandParser.parse("五块", context())
        assertEquals(500L, draft.amountCents)
        assertEquals("", draft.keyword)
        assertEquals("", draft.note)
        assertNull(draft.category)
        assertEquals(2L, draft.accountId)
    }

    // ---------------- 金额：中文数字 / 混合 / 表达式 / 无效 / 多金额 ----------------

    @Test
    fun amount_chineseAndMixedVariants() {
        val cases = listOf(
            "五块" to 500L,
            "十二元" to 1200L,
            "二十" to 2000L,
            "一百二" to 12_000L,
            "一百零二元" to 10_200L,
            "两块五" to 250L,
            "五毛" to 50L,
            "五毛钱" to 50L,
            "一块五毛" to 150L,
            "一块半" to 150L,
            "一百二块" to 12_000L,
            "两千三" to 230_000L,
            "100块5" to 10_050L,
            "12.5块" to 1250L,
            "12.5" to 1250L,
            "¥30" to 3000L,
            "￥30元" to 3000L,
            "5快" to 500L,
            "5员" to 500L,
            "５元" to 500L,
            "五塊" to 500L,
            "三十元" to 3000L,
            "买菜5" to 500L,
            "发工资8000" to 800_000L,
        )
        cases.forEach { (text, expected) ->
            val (cents, issue) = VoiceCommandParser.amountForTest(text)
            assertNull("issue for $text", issue)
            assertEquals("amount for $text", expected, cents)
        }
    }

    @Test
    fun amount_rejectsAndReportsIssues() {
        assertEquals(VoiceAmountIssue.NO_AMOUNT, VoiceCommandParser.amountForTest("买菜").second)
        assertNull(VoiceCommandParser.amountForTest("买菜").first)

        assertEquals(VoiceAmountIssue.MULTIPLE_AMOUNTS, VoiceCommandParser.amountForTest("买菜5元 打车10元").second)
        assertEquals(VoiceAmountIssue.INVALID_AMOUNT, VoiceCommandParser.amountForTest("买菜0元").second)
        assertEquals(VoiceAmountIssue.INVALID_AMOUNT, VoiceCommandParser.amountForTest("买菜 100000000元").second)
        assertEquals(VoiceAmountIssue.INVALID_AMOUNT, VoiceCommandParser.amountForTest("买菜 -5元").second)
        assertEquals(VoiceAmountIssue.INVALID_AMOUNT, VoiceCommandParser.amountForTest("负五元").second)
        assertEquals(VoiceAmountIssue.INVALID_AMOUNT, VoiceCommandParser.amountForTest("打车12.345元").second)
    }

    @Test
    fun amount_ignoresQuantityTimeAndTogetherWords() {
        assertEquals(VoiceAmountIssue.NO_AMOUNT, VoiceCommandParser.amountForTest("买一送一").second)
        assertEquals(VoiceAmountIssue.NO_AMOUNT, VoiceCommandParser.amountForTest("一块去吃饭").second)
        assertEquals(VoiceAmountIssue.NO_AMOUNT, VoiceCommandParser.amountForTest("买了两个苹果").second)

        val parcel = VoiceCommandParser.parse("8点 吃早饭 12元", context())
        assertEquals(1200L, parcel.amountCents)
        assertEquals(today, parcel.occurredOn)

        val apples = VoiceCommandParser.parse("买3个苹果花了15元", context())
        assertEquals(1500L, apples.amountCents)
        assertEquals("买3个苹果", apples.note)
    }

    @Test
    fun amount_expressions_useLeftToRightEvaluation() {
        val taxi = VoiceCommandParser.parse("打车 30减5", context())
        assertEquals(2500L, taxi.amountCents)
        assertTrue(taxi.fromExpression)

        val plus = VoiceCommandParser.parse("12加5.5", context())
        assertEquals(1750L, plus.amountCents)
        assertTrue(plus.fromExpression)

        val withUnits = VoiceCommandParser.parse("30元减5元", context())
        assertEquals(2500L, withUnits.amountCents)

        assertEquals(VoiceAmountIssue.INVALID_AMOUNT, VoiceCommandParser.amountForTest("5减5").second)
        assertEquals(VoiceAmountIssue.INVALID_AMOUNT, VoiceCommandParser.amountForTest("5减10").second)
    }

    @Test
    fun parseFailure_keepsOtherSlotsForManualEdit() {
        val draft = VoiceCommandParser.parse("昨天打车", context())
        assertEquals(VoiceAmountIssue.NO_AMOUNT, draft.amountIssue)
        assertNull(draft.amountCents)
        assertFalse(draft.ready)
        assertEquals(TxnType.EXPENSE, draft.type)
        assertEquals(today - 1, draft.occurredOn)
        assertEquals("打车", draft.note)
        assertEquals(VoiceCategoryTarget.Existing(2, "交通", CategoryType.EXPENSE), draft.category)

        val ambiguous = VoiceCommandParser.parse("买菜5元 打车10元", context())
        assertEquals(VoiceAmountIssue.MULTIPLE_AMOUNTS, ambiguous.amountIssue)
        assertNull(ambiguous.amountCents)
    }

    // ---------------- 日期 ----------------

    @Test
    fun date_relativeAbsoluteAndWeekForms() {
        assertEquals(today to false, VoiceCommandParser.parseDateForTest("今天买菜", today))
        assertEquals((today - 1) to false, VoiceCommandParser.parseDateForTest("昨天买菜", today))
        assertEquals((today - 2) to false, VoiceCommandParser.parseDateForTest("前天买菜", today))

        val dec25 = LocalDate.of(2026, 12, 25).toEpochDay()
        assertEquals(dec25 to false, VoiceCommandParser.parseDateForTest("12月25日买菜", today))
        assertEquals(dec25 to false, VoiceCommandParser.parseDateForTest("25号买菜", today))

        val lastWed = LocalDate.of(2026, 12, 23).toEpochDay()
        assertEquals(lastWed to false, VoiceCommandParser.parseDateForTest("上周三买菜", today))

        val futureMonthDay = VoiceCommandParser.parseDateForTest("12月30日买菜", today)
        assertEquals(today to true, futureMonthDay)
        val futureWeek = VoiceCommandParser.parseDateForTest("本周五买菜", today)
        assertEquals(today to true, futureWeek)
    }

    @Test
    fun futureDateClampedToToday_marksAdjustedInDraft() {
        val draft = VoiceCommandParser.parse("12月30日 买菜 5元", context())
        assertEquals(today, draft.occurredOn)
        assertTrue(draft.dateAdjustedToToday)
        assertEquals(500L, draft.amountCents)
    }

    @Test
    fun dateNumbersAreNotTreatedAsAmounts() {
        val draft = VoiceCommandParser.parse("12月25日 买菜 20元", context())
        assertEquals(2000L, draft.amountCents)
        assertEquals(LocalDate.of(2026, 12, 25).toEpochDay(), draft.occurredOn)
    }

    // ---------------- 账户与其他 ----------------

    @Test
    fun accountExplicitKeyword_overridesLastUsed() {
        val draft = VoiceCommandParser.parse("现金买菜 12元", context())
        assertEquals(1L, draft.accountId)
        assertEquals("现金", draft.accountName)
    }

    @Test
    fun accountFallback_firstAccountWhenNoLastUsed() {
        val draft = VoiceCommandParser.parse("买菜 5 元", context(lastAccountId = null))
        assertEquals(1L, draft.accountId)
        assertEquals("现金", draft.accountName)
    }

    @Test
    fun incomeWithoutAmount_keepsTypeAndCategoryForManualEdit() {
        val draft = VoiceCommandParser.parse("发工资", context())
        assertEquals(TxnType.INCOME, draft.type)
        assertEquals(VoiceAmountIssue.NO_AMOUNT, draft.amountIssue)
        assertEquals(VoiceCategoryTarget.Existing(21, "工资", CategoryType.INCOME), draft.category)
    }

    @Test
    fun emptyText_returnsNoAmountDraft() {
        val draft = VoiceCommandParser.parse("   ", context())
        assertEquals(VoiceAmountIssue.NO_AMOUNT, draft.amountIssue)
        assertEquals(TxnType.EXPENSE, draft.type)
        assertEquals(today, draft.occurredOn)
        assertEquals("", draft.keyword)
        assertNull(draft.category)
    }

    @Test
    fun keywordTruncatesToEightCodePoints() {
        val draft = VoiceCommandParser.parse("买个新出的无线蓝牙耳机 399元", context())
        assertEquals(39_900L, draft.amountCents)
        assertEquals("买个新出无线蓝牙", draft.keyword) // 备注清洗去掉「了」「的」后取前 8 个码点
        assertNotNull(draft.category)
        assertEquals(VoiceCategoryTarget.New("买个新出无线蓝牙", CategoryType.EXPENSE), draft.category)
    }

    @Test
    fun longNoteIsTruncatedToHundredCodePoints() {
        val text = "买".repeat(120) + " 10元"
        val draft = VoiceCommandParser.parse(text, context())
        assertEquals(100, draft.note.codePointCount(0, draft.note.length))
        assertEquals(1000L, draft.amountCents)
    }

    @Test
    fun phoneticChineseNumberParsing() {
        assertEquals(5L, VoiceCommandParser.parseChineseInteger("五"))
        assertEquals(10L, VoiceCommandParser.parseChineseInteger("十"))
        assertEquals(12L, VoiceCommandParser.parseChineseInteger("十二"))
        assertEquals(20L, VoiceCommandParser.parseChineseInteger("二十"))
        assertEquals(120L, VoiceCommandParser.parseChineseInteger("一百二"))
        assertEquals(102L, VoiceCommandParser.parseChineseInteger("一百零二"))
        assertEquals(250L, VoiceCommandParser.parseChineseInteger("两百五"))
        assertEquals(2300L, VoiceCommandParser.parseChineseInteger("两千三"))
        assertEquals(12_000L, VoiceCommandParser.parseChineseInteger("一万二"))
        assertEquals(10_002L, VoiceCommandParser.parseChineseInteger("一万零二"))
        assertNull(VoiceCommandParser.parseChineseInteger("一二"))
        assertNull(VoiceCommandParser.parseChineseInteger("百"))
    }
}
