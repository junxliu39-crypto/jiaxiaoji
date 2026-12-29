package com.iwip.qingci.domain.model

import com.iwip.qingci.core.util.Money
import com.iwip.qingci.core.util.NameNormalizer
import java.math.BigDecimal
import java.time.LocalDate

/**
 * 语音记账本地语义解析器（方案 6.14.3，纯 JVM、无网络、无 Android 依赖）：
 *
 * ```
 * 转写文本 → 归一化 → 日期抽取 → 账户提及 → 金额抽取 → 类型判定 → 槽位清洗 → 分类 / 账户映射 → VoiceDraft
 * ```
 *
 * 设计约束：
 * - 只产出草稿，不落库；确认 / 修改由界面与用例完成；
 * - 金额必须唯一：出现多个无法归并的金额、0 / 负数 / 超上限 / 多于两位小数、或完全没听到金额时，
 *   返回 [VoiceAmountIssue]，由界面保留原文并转手动编辑；
 * - 中文数字支持口语省略（「一百二」=120、「两块五」=2.5、「一块五毛」=1.5）；不支持「12.345」等三位小数；
 * - 繁简转换只覆盖金额 / 记账常见字（不引入完整繁简词库）；
 * - 分类：`voice_alias` 个人别名 → 精确同名 → 同义词词典（目标已存在才归入）→ 以关键词新建。
 */
object VoiceCommandParser {
    const val MAX_KEYWORD_LENGTH = 8
    const val MAX_NOTE_LENGTH = 100

    private const val CN_NUM_CHARS = "零〇一二两三四五六七八九十百千万亿"
    private val CN_DIGITS: Map<Char, Int> = mapOf(
        '零' to 0, '〇' to 0, '一' to 1, '二' to 2, '两' to 2, '三' to 3, '四' to 4,
        '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9,
    )
    private val CN_UNITS: Map<Char, Long> = mapOf('十' to 10L, '百' to 100L, '千' to 1000L)

    /** 常见繁体 → 简体（仅覆盖记账 / 金额 / 日期 / 账户相关字，未命中保留原字）。 */
    private val TRADITIONAL_TO_SIMPLIFIED: Map<Char, Char> = mapOf(
        '塊' to '块', '圓' to '圆', '錢' to '钱', '買' to '买', '賣' to '卖', '飯' to '饭', '麵' to '面',
        '車' to '车', '轉' to '转', '賬' to '账', '帳' to '账', '現' to '现', '儲' to '储', '銀' to '银',
        '貸' to '贷', '費' to '费', '話' to '话', '電' to '电', '網' to '网', '機' to '机', '個' to '个',
        '兩' to '两', '萬' to '万', '億' to '亿', '點' to '点', '時' to '时', '鍾' to '钟', '頭' to '头',
        '這' to '这', '裡' to '里', '裏' to '里', '為' to '为', '給' to '给', '過' to '过', '進' to '进',
        '單' to '单', '據' to '据', '號' to '号', '週' to '周', '兒' to '儿', '發' to '发', '與' to '与',
        '從' to '从', '還' to '还', '紅' to '红', '禮' to '礼', '報' to '报', '銷' to '销', '獎' to '奖',
        '藥' to '药', '醫' to '医', '書' to '书', '課' to '课', '學' to '学', '戲' to '戏', '遊' to '游',
        '樂' to '乐', '麼' to '么', '沒' to '没', '開' to '开', '關' to '关', '門' to '门', '東' to '东',
        '額' to '额', '幣' to '币', '聯' to '联', '員' to '员', '會' to '会', '計' to '计', '價' to '价',
        '務' to '务', '飾' to '饰',
    )

    private val TYPO_KUAI = Regex("([0-9零〇一二两三四五六七八九十百千万亿])\\s*快(?!点|乐|递|速|餐|手)")
    private val TYPO_YUAN = Regex("([0-9零〇一二两三四五六七八九十百千万亿])\\s*员")

    private val DIRECT_DATE_REGEX = Regex("前天|昨天|昨日|今天|今日")
    private val MONTH_DAY_REGEX =
        Regex("([0-9]{1,2}|[零〇一二两三四五六七八九十]{1,3})\\s*月\\s*([0-9]{1,2}|[零〇一二两三四五六七八九十]{1,3})\\s*[日号]?")
    private val DAY_ONLY_REGEX = Regex("([0-9]{1,2}|[零〇一二两三四五六七八九十]{1,3})\\s*[日号](?![楼线车房门])")
    private val WEEK_REGEX = Regex("(上上|上|本|这|下)?\\s*(?:周|星期|礼拜)\\s*([一二三四五六日天])")
    private val WEEK_DAY_CHARS = "一二三四五六日天"

    private const val NUM_TOKEN = "(?:[0-9]+(?:\\.[0-9]+)?|[$CN_NUM_CHARS]+)"
    private val YEN_PREFIX_REGEX = Regex("¥\\s*([0-9]+(?:\\.[0-9]+)?)\\s*(?:元|块钱|块|圆)?")
    private val YUAN_UNIT_REGEX = Regex(
        "($NUM_TOKEN)\\s*(块钱|块|元|圆)\\s*(?:([0-9一二两三四五六七八九]|半)(?![0-9元块圆])\\s*(?:毛|角)?)?\\s*(?:钱)?",
    )
    private val JIAO_UNIT_REGEX = Regex("($NUM_TOKEN)\\s*(?:毛|角)\\s*(?:钱)?")
    private val BARE_ARABIC_REGEX = Regex("[0-9]+(?:\\.[0-9]+)?")
    private val CN_NUM_REGEX = Regex("[$CN_NUM_CHARS]+")
    private val EXPR_REGEX = Regex("(?:$NUM_TOKEN)(?:\\s*(?:元|块钱|块))?(?:\\s*[加减+\\-]\\s*(?:$NUM_TOKEN)(?:\\s*(?:元|块钱|块))?)+")
    private val EXPR_TOKEN_REGEX = Regex("[0-9]+(?:\\.[0-9]+)?|[$CN_NUM_CHARS]+|[加减+\\-]")

    /** 裸数字（无货币单位）后面若紧跟这些字，说明是数量 / 日期 / 时间 / 序号，不作金额。 */
    private const val BARE_SUFFIX_CHARS =
        "个件斤克瓶包杯份只盒袋箱次人天年月日号点时分秒周岁米楼路张支条本台辆双套对位名篇首部间层排班届级期倍成折顿碗盘根把副顶所架艘匹多元块圆毛角钱两半来多些%"

    private const val CN_STOP_TOKENS = "千万 万一 一起 一下 一定 一直 一样 一些 一边 一般 一早 一手 百万 十分"
    private val CN_STOP_SET: Set<String> = CN_STOP_TOKENS.split(' ').toSet()

    /** 单字中文数字（弱金额）只在前接这些消费 / 收入动词或语气词、且位于边界时视为金额。 */
    private const val SINGLE_CN_HINTS = "花付用收转发赚退买要给共了是到"

    private const val YI_KUAI_NON_MONEY_NEXT = "去儿走吃玩来看做睡聊学住唱逛游买打干搞上班"

    /** 去掉首尾空白、全角转半角、常见繁转简、标点转空格、纠正「快→块 / 员→元」；保留数字、小数点与加减号。 */
    internal fun normalizeText(raw: String): String {
        val out = StringBuilder(raw.length)
        for (ch in raw) {
            var c = when {
                ch == '\u3000' -> ' '
                ch in '\uFF01'..'\uFF5E' -> (ch.code - 0xFEE0).toChar()
                ch == '￥' || ch == '¥' -> '¥'
                ch == '−' || ch == '﹣' -> '-'
                else -> ch
            }
            c = TRADITIONAL_TO_SIMPLIFIED[c] ?: c
            when {
                c.isWhitespace() -> out.append(' ')
                c.isLetterOrDigit() -> out.append(c)
                c in ".+-¥%" -> out.append(c)
                else -> out.append(' ')
            }
        }
        var text = out.toString()
        text = TYPO_KUAI.replace(text) { "${it.groupValues[1]}块" }
        text = TYPO_YUAN.replace(text) { "${it.groupValues[1]}元" }
        return text.replace(Regex("\\s+"), " ").trim()
    }

    /**
     * 解析一句语音转写文本。
     * @param rawText 识别引擎输出的原文（或直接输入的短句），不做长度限制，但备注 / 关键词会截断
     * @param context 当前日期、未归档账户（按排序）、未归档分类与 voice_alias
     */
    fun parse(rawText: String, context: VoiceParseContext): VoiceDraft {
        val original = rawText.trim()
        val text = normalizeText(original)
        val todayDate = LocalDate.ofEpochDay(context.today)

        val date = findDate(text, todayDate)
        val mask = text.toCharArray()
        date?.let { maskRange(mask, it.range) }
        val dateMasked = String(mask)

        val mentions = findAccountMentions(dateMasked, context.accounts)
        mentions.forEach { maskRange(mask, it.range) }
        val accountMasked = String(mask)

        val amount = extractAmount(accountMasked)
        if (amount is AmountOutcome.Single) maskRange(mask, amount.range)

        val residual = String(mask)
        val type = detectType(text)
        val note = cleanResidual(residual)
        val keyword = buildKeyword(note, type)
        val category = resolveCategory(keyword, type, context)
        val accounts = resolveAccounts(type, mentions, dateMasked, context)

        return VoiceDraft(
            rawText = original,
            type = type,
            amountCents = (amount as? AmountOutcome.Single)?.cents,
            amountIssue = when (amount) {
                AmountOutcome.None -> VoiceAmountIssue.NO_AMOUNT
                is AmountOutcome.Multiple -> VoiceAmountIssue.MULTIPLE_AMOUNTS
                is AmountOutcome.Invalid -> VoiceAmountIssue.INVALID_AMOUNT
                is AmountOutcome.Single -> null
            },
            category = category,
            keyword = keyword,
            accountId = accounts.accountId,
            accountName = accounts.accountName,
            toAccountId = accounts.toAccountId,
            toAccountName = accounts.toAccountName,
            occurredOn = date?.epochDay ?: context.today,
            dateAdjustedToToday = date?.adjusted ?: false,
            note = note,
            fromExpression = (amount as? AmountOutcome.Single)?.fromExpression ?: false,
        )
    }

    // ---------------------------------------------------------------------------------------------
    // 日期
    // ---------------------------------------------------------------------------------------------

    private data class DateHit(val range: IntRange, val epochDay: Long, val adjusted: Boolean)

    private fun findDate(text: String, today: LocalDate): DateHit? {
        val todayEpoch = today.toEpochDay()
        val hits = ArrayList<DateHit>()

        fun resolve(date: LocalDate): Pair<Long, Boolean> =
            if (date.toEpochDay() > todayEpoch) todayEpoch to true else date.toEpochDay() to false

        DIRECT_DATE_REGEX.findAll(text).forEach { m ->
            val offset = when (m.value) {
                "昨天", "昨日" -> -1L
                "前天" -> -2L
                else -> 0L
            }
            hits += DateHit(m.range, todayEpoch + offset, false)
        }

        val monthDayMatches = MONTH_DAY_REGEX.findAll(text).toList()
        monthDayMatches.forEach { m ->
            val month = parseSmallNumber(m.groupValues[1])
            val day = parseSmallNumber(m.groupValues[2])
            if (month != null && day != null && month in 1..12 && day in 1..31) {
                val date = runCatching { LocalDate.of(today.year, month.toInt(), day.toInt()) }.getOrNull()
                if (date != null) {
                    val (epoch, adjusted) = resolve(date)
                    hits += DateHit(m.range, epoch, adjusted)
                }
            }
        }

        DAY_ONLY_REGEX.findAll(text).forEach { m ->
            if (monthDayMatches.any { m.range.first <= it.range.last && m.range.last >= it.range.first }) return@forEach
            val day = parseSmallNumber(m.groupValues[1]) ?: return@forEach
            if (day in 1..31) {
                val date = runCatching { LocalDate.of(today.year, today.monthValue, day.toInt()) }.getOrNull()
                if (date != null) {
                    val (epoch, adjusted) = resolve(date)
                    hits += DateHit(m.range, epoch, adjusted)
                }
            }
        }

        WEEK_REGEX.findAll(text).forEach { m ->
            val prefix = m.groupValues[1]
            val targetChar = m.groupValues[2]
            val targetDow = WEEK_DAY_CHARS.indexOf(targetChar) + 1
            if (targetDow <= 0) return@forEach
            val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
            val baseMonday = when (prefix) {
                "上" -> monday.minusWeeks(1)
                "上上" -> monday.minusWeeks(2)
                "下" -> monday.plusWeeks(1)
                else -> monday
            }
            val date = baseMonday.plusDays((targetDow - 1).toLong())
            val (epoch, adjusted) = resolve(date)
            hits += DateHit(m.range, epoch, adjusted)
        }

        return hits.minWithOrNull(compareBy<DateHit> { it.range.first }.thenByDescending { it.range.last })
    }

    private fun parseSmallNumber(token: String): Int? {
        if (token.isEmpty()) return null
        return token.toIntOrNull() ?: parseChineseInteger(token)?.let { value ->
            if (value in Int.MIN_VALUE..Int.MAX_VALUE) value.toInt() else null
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 账户提及
    // ---------------------------------------------------------------------------------------------

    private data class AccountMention(val account: VoiceAccountRef, val keyword: String, val range: IntRange)

    private fun accountKeywords(account: VoiceAccountRef): List<String> {
        val rawName = account.name
        val keywords = linkedSetOf(NameNormalizer.normalize(rawName))
        when {
            "微信" in rawName -> keywords += "微信"
            "支付宝" in rawName -> keywords += "支付宝"
            "储蓄卡" in rawName || "借记卡" in rawName -> {
                keywords += "储蓄卡"
                keywords += "借记卡"
                keywords += "银行卡"
            }
            "信用卡" in rawName -> keywords += "信用卡"
            "花呗" in rawName -> keywords += "花呗"
            "现金" in rawName -> keywords += "现金"
        }
        return keywords.filter { it.isNotEmpty() }
    }

    /** 最长关键词优先、从左到右扫描账户提及（同一位置优先更长的账户全名）。 */
    private fun findAccountMentions(text: String, accounts: List<VoiceAccountRef>): List<AccountMention> {
        if (accounts.isEmpty()) return emptyList()
        val entries = accounts
            .flatMap { account -> accountKeywords(account).map { keyword -> keyword to account } }
            .sortedByDescending { it.first.length }
        val result = ArrayList<AccountMention>()
        var index = 0
        while (index < text.length) {
            val hit = entries.firstOrNull { (keyword, _) -> text.regionMatches(index, keyword, 0, keyword.length) }
            if (hit == null) {
                index++
            } else {
                val (keyword, account) = hit
                result += AccountMention(account, keyword, index until index + keyword.length)
                index += keyword.length
            }
        }
        return result
    }

    private data class ResolvedAccounts(
        val accountId: Long?,
        val accountName: String?,
        val toAccountId: Long?,
        val toAccountName: String?,
    )

    private fun resolveAccounts(
        type: TxnType,
        mentions: List<AccountMention>,
        dateMaskedText: String,
        context: VoiceParseContext,
    ): ResolvedAccounts {
        val all = context.accounts
        if (type != TxnType.TRANSFER) {
            val account = mentions.firstOrNull()?.account
                ?: all.firstOrNull { it.id == context.lastAccountId }
                ?: all.firstOrNull()
            return ResolvedAccounts(account?.id, account?.name, null, null)
        }

        fun defaultExcluding(excludeId: Long?): VoiceAccountRef? =
            all.firstOrNull { it.id == context.lastAccountId && it.id != excludeId }
                ?: all.firstOrNull { it.id != excludeId }

        fun otherThan(accountId: Long?): VoiceAccountRef? = all.firstOrNull { it.id != accountId }

        val from: VoiceAccountRef?
        val to: VoiceAccountRef?
        if (mentions.size >= 2) {
            from = mentions[0].account
            to = mentions[1].account
        } else if (mentions.size == 1) {
            val mention = mentions[0]
            val before = dateMaskedText.substring(0, mention.range.first).filterNot { it.isWhitespace() }
            val isCredit = mention.account.type == AccountType.CREDIT || "信用卡" in mention.account.name
            when {
                before.endsWith("从") -> {
                    from = mention.account
                    // 「从支付宝提现」优先到储蓄卡；其他情况取排序最前的其他账户
                    val debit = if ("提现" in dateMaskedText) {
                        all.firstOrNull { it.type == AccountType.DEBIT && it.id != mention.account.id }
                    } else {
                        null
                    }
                    to = debit ?: otherThan(mention.account.id)
                }
                before.endsWith("还") && isCredit -> {
                    to = mention.account
                    from = defaultExcluding(mention.account.id)
                }
                "还信用卡" in dateMaskedText && isCredit -> {
                    to = mention.account
                    from = defaultExcluding(mention.account.id)
                }
                before.endsWith("给") || before.endsWith("到") || before.endsWith("入") -> {
                    to = mention.account
                    from = defaultExcluding(mention.account.id)
                }
                else -> {
                    from = mention.account
                    to = otherThan(mention.account.id)
                }
            }
        } else {
            from = defaultExcluding(null)
            to = otherThan(from?.id)
        }
        return ResolvedAccounts(from?.id, from?.name, to?.id, to?.name)
    }

    // ---------------------------------------------------------------------------------------------
    // 类型
    // ---------------------------------------------------------------------------------------------

    private val REFUND_WORDS = listOf("退货", "退款", "退回", "退了")
    private val TRANSFER_WORDS = listOf("转给", "转到", "转入", "转出", "提现", "还信用卡")
    private val TRANSFER_FROM_TO_REGEX = Regex("从.{1,16}?转")
    private val TRANSFER_ROUTE_REGEX = Regex("转\\s*(?:[$CN_NUM_CHARS]+|[0-9]|给|到|入|出)")
    private val INCOME_WORDS = listOf(
        "发工资", "工资", "进账", "到账", "奖金", "利息", "收了红包", "收红包",
        "收款", "收入", "赚了", "分红", "稿费", "租金", "报销到账",
    )
    private val RECEIVED_REGEX = Regex("收到.{0,6}?(?:钱|款|红包|工资|奖金|利息|报销|转账|礼金|佣金|分红|收入)")

    private fun detectType(text: String): TxnType {
        if (REFUND_WORDS.any { it in text }) return TxnType.REFUND
        if (TRANSFER_WORDS.any { it in text } ||
            TRANSFER_FROM_TO_REGEX.containsMatchIn(text) ||
            TRANSFER_ROUTE_REGEX.containsMatchIn(text)
        ) {
            return TxnType.TRANSFER
        }
        if (INCOME_WORDS.any { it in text } || RECEIVED_REGEX.containsMatchIn(text)) return TxnType.INCOME
        return TxnType.EXPENSE
    }

    // ---------------------------------------------------------------------------------------------
    // 金额
    // ---------------------------------------------------------------------------------------------

    private sealed interface AmountOutcome {
        data object None : AmountOutcome
        data class Multiple(val count: Int) : AmountOutcome
        data class Invalid(val raw: String) : AmountOutcome
        data class Single(val cents: Long, val range: IntRange, val raw: String, val fromExpression: Boolean) : AmountOutcome
    }

    private data class AmountCandidate(val cents: Long?, val range: IntRange, val raw: String, val fromExpression: Boolean)

    private fun extractAmount(text: String): AmountOutcome {
        val taken = BooleanArray(text.length)
        val candidates = ArrayList<AmountCandidate>()

        // 1. 加减表达式（如「30减5」「12加5.5」「30元减5元」），复用顺序求值口径
        EXPR_REGEX.findAll(text).forEach { match ->
            if (overlaps(taken, match.range)) return@forEach
            mark(taken, match.range)
            val cents = evaluateExpression(match.value)
            candidates += AmountCandidate(cents, match.range, match.value.trim(), fromExpression = true)
        }

        // 2. ¥ / ￥ 前缀
        YEN_PREFIX_REGEX.findAll(text).forEach { match ->
            if (overlaps(taken, match.range)) return@forEach
            mark(taken, match.range)
            val cents = toCents(parseNumberToYuan(match.groupValues[1]))
            candidates += AmountCandidate(
                cents = if (isNegativeContext(text, match.range.first)) null else cents,
                range = match.range,
                raw = match.value.trim(),
                fromExpression = false,
            )
        }

        // 3. 元 / 块 / 圆（可带角 / 分口头小数：两块五、五块二毛、100块5、一块五毛）
        YUAN_UNIT_REGEX.findAll(text).forEach { match ->
            if (overlaps(taken, match.range)) return@forEach
            val numberToken = match.groupValues[1]
            val unit = match.groupValues[2]
            val tail = match.groupValues[3]
            mark(taken, match.range)
            if (isYiKuaiColloquial(text, match.range, numberToken, unit, tail)) return@forEach
            val base = parseNumberToYuan(numberToken)
            var cents: Long? = null
            if (base != null) {
                val total = when {
                    tail.isEmpty() -> base
                    tail == "半" -> base + HALF
                    else -> base + tailDigitValue(tail).divide(TEN)
                }
                cents = toCents(total)
            }
            if (isNegativeContext(text, match.range.first)) cents = null
            candidates += AmountCandidate(cents, match.range, match.value.trim(), fromExpression = false)
        }

        // 4. 毛 / 角（五毛 = 0.5、五毛钱 = 0.5）
        JIAO_UNIT_REGEX.findAll(text).forEach { match ->
            if (overlaps(taken, match.range)) return@forEach
            mark(taken, match.range)
            val base = parseNumberToYuan(match.groupValues[1])
            var cents = base?.divide(TEN)?.let(::toCents)
            if (isNegativeContext(text, match.range.first)) cents = null
            candidates += AmountCandidate(cents, match.range, match.value.trim(), fromExpression = false)
        }

        // 5. 裸阿拉伯数字（买菜5 / 花了20 / 发工资8000），排除数量、日期、时间与序号
        BARE_ARABIC_REGEX.findAll(text).forEach { match ->
            if (overlaps(taken, match.range)) return@forEach
            if (!isBareArabicAmount(text, match.range)) return@forEach
            mark(taken, match.range)
            var cents = toCents(runCatching { BigDecimal(match.value) }.getOrNull())
            if (isNegativeContext(text, match.range.first)) cents = null
            candidates += AmountCandidate(cents, match.range, match.value, fromExpression = false)
        }

        // 6. 裸中文数字（二十 / 一百二），单字弱金额仅在消费动词后且位于边界时采纳
        CN_NUM_REGEX.findAll(text).forEach { match ->
            if (overlaps(taken, match.range)) return@forEach
            if (!isBareChineseAmount(text, match.range)) return@forEach
            mark(taken, match.range)
            val value = parseChineseInteger(match.value)
            var cents = value?.let { toCents(BigDecimal.valueOf(it)) }
            if (isNegativeContext(text, match.range.first)) cents = null
            candidates += AmountCandidate(cents, match.range, match.value, fromExpression = false)
        }

        return when {
            candidates.isEmpty() -> AmountOutcome.None
            candidates.size > 1 -> AmountOutcome.Multiple(candidates.size)
            else -> {
                val only = candidates[0]
                if (only.cents == null) AmountOutcome.Invalid(only.raw)
                else AmountOutcome.Single(only.cents, only.range, only.raw, only.fromExpression)
            }
        }
    }

    private fun mark(taken: BooleanArray, range: IntRange) {
        for (i in range) {
            if (i in taken.indices) taken[i] = true
        }
    }

    private fun overlaps(taken: BooleanArray, range: IntRange): Boolean =
        range.any { it in taken.indices && taken[it] }

    private fun isNegativeContext(text: String, start: Int): Boolean {
        var i = start - 1
        while (i >= 0 && text[i] == ' ') i--
        if (i < 0) return false
        return text[i] == '-' || text[i] == '负'
    }

    /** 「一块去 / 一块玩」中的「一块」表示「一起」，不当作金额。 */
    private fun isYiKuaiColloquial(text: String, range: IntRange, numberToken: String, unit: String, tail: String): Boolean {
        if (numberToken != "一" || unit != "块" || tail.isNotEmpty()) return false
        val next = nextNonSpaceChar(text, range.last + 1) ?: return false
        return next in YI_KUAI_NON_MONEY_NEXT
    }

    private fun isBareArabicAmount(text: String, range: IntRange): Boolean {
        val start = range.first
        val end = range.last + 1
        val prevIndex = prevNonSpaceIndex(text, start - 1)
        if (prevIndex >= 0) {
            val prev = text[prevIndex]
            if (prev == '¥' || prev == '第' || prev == '周' || prev == '月' || prev == '年' || prev == '号') return false
            if (prev in 'a'..'z' || prev in 'A'..'Z' || prev == '_') return false
        }
        val nextIndex = nextNonSpaceIndex(text, end)
        if (nextIndex >= 0) {
            val next = text[nextIndex]
            if (next in BARE_SUFFIX_CHARS) return false
            if (next in 'a'..'z' || next in 'A'..'Z' || next == '_') return false
        }
        return true
    }

    private fun isBareChineseAmount(text: String, range: IntRange): Boolean {
        val token = text.substring(range.first, range.last + 1)
        if (token in CN_STOP_SET) return false

        val prevIndex = prevNonSpaceIndex(text, range.first - 1)
        val prev = if (prevIndex >= 0) text[prevIndex] else null
        if (prev != null && prev in "第周月年期星礼初") return false

        val nextIndex = nextNonSpaceIndex(text, range.last + 1)
        val next = if (nextIndex >= 0) text[nextIndex] else null
        if (next != null && next in BARE_SUFFIX_CHARS) return false

        val strong = token.codePointCount(0, token.length) >= 2 || token.any { it in "十百千万亿" }
        if (strong) return true

        // 单字数字：必须位于句末 / 语气词前，且前接消费或收入相关字，避免把「一起」「一箱」等当金额
        val atBoundary = next == null || next in "了吧啊呢呀哦嘛呗"
        val hasHint = prev != null && prev in SINGLE_CN_HINTS
        return atBoundary && hasHint
    }

    private fun parseNumberToYuan(token: String): BigDecimal? {
        if (token.isEmpty()) return null
        if (token.all { it.isDigit() || it == '.' }) {
            return runCatching { BigDecimal(token) }.getOrNull()
        }
        val integer = parseChineseInteger(token) ?: return null
        return BigDecimal.valueOf(integer)
    }

    private fun tailDigitValue(token: String): BigDecimal {
        val digit = if (token.length == 1) {
            CN_DIGITS[token[0]] ?: token.toIntOrNull() ?: 0
        } else {
            token.toIntOrNull() ?: 0
        }
        return BigDecimal(digit)
    }

    /** 元 → 分：拒绝多于两位小数、非正数、超过单笔上限与溢出。 */
    private fun toCents(yuan: BigDecimal?): Long? {
        if (yuan == null) return null
        return try {
            val scaled = yuan.movePointRight(2).stripTrailingZeros()
            if (scaled.scale() > 0) return null
            val cents = scaled.longValueExact()
            if (!Money.isValidAmount(cents)) null else cents
        } catch (_: ArithmeticException) {
            null
        }
    }

    private fun evaluateExpression(expression: String): Long? {
        val tokens = EXPR_TOKEN_REGEX.findAll(expression).map { it.value }.toList()
        var acc: BigDecimal? = null
        var pending: Char? = null
        for (token in tokens) {
            when (token) {
                "加", "+" -> {
                    if (acc == null || pending != null) return null
                    pending = '+'
                }
                "减", "-" -> {
                    if (acc == null || pending != null) return null
                    pending = '-'
                }
                else -> {
                    val value = parseNumberToYuan(token) ?: return null
                    if (acc == null) {
                        acc = value
                    } else {
                        val op = pending ?: return null
                        acc = if (op == '+') acc + value else acc - value
                        pending = null
                    }
                }
            }
        }
        if (acc == null || pending != null) return null
        return toCents(acc)
    }

    /**
     * 中文整数：支持 零 / 一…九 / 两 / 十百千万亿；
     * 口语省略尾数按前一单位缩放（一百二 = 120、两千三 = 2300、一万二 = 12000），带「零」时不缩放（一百零二 = 102）。
     */
    internal fun parseChineseInteger(raw: String): Long? {
        if (raw.isEmpty()) return null
        var total = 0L
        var section = 0L
        var number = 0L
        var hasZero = false
        var lastUnit = 0L
        var trailingAfterUnit = false
        for (ch in raw) {
            val digit = CN_DIGITS[ch]
            if (digit != null) {
                if (digit == 0) {
                    hasZero = true
                    number = 0
                    trailingAfterUnit = false
                } else {
                    if (number != 0L) return null
                    number = digit.toLong()
                }
                continue
            }
            val unit = CN_UNITS[ch]
            if (unit != null) {
                if (number == 0L) {
                    if (ch == '十' && section == 0L) number = 1 else return null
                }
                section += number * unit
                number = 0
                hasZero = false
                lastUnit = unit
                trailingAfterUnit = true
                continue
            }
            if (ch == '万' || ch == '亿') {
                if (section == 0L && number == 0L) return null
                if (ch == '万') {
                    total += (section + number) * 10_000L
                } else {
                    total = (total + section + number) * 100_000_000L
                }
                section = 0
                number = 0
                hasZero = false
                lastUnit = if (ch == '万') 10_000L else 100_000_000L
                trailingAfterUnit = true
                continue
            }
            return null
        }
        var value = total + section
        if (number != 0L) {
            value += if (trailingAfterUnit && !hasZero && lastUnit >= 10L) number * (lastUnit / 10) else number
        }
        return value.takeIf { it >= 0 }
    }

    // ---------------------------------------------------------------------------------------------
    // 备注 / 关键词清洗与分类映射
    // ---------------------------------------------------------------------------------------------

    private val FILLER_WORDS = listOf(
        "花了", "付了", "用了", "买了", "收了", "发了", "退了",
        "退货", "退款", "退回", "转给", "转到", "转入", "转出",
        "收到", "进账", "到账", "提现",
    )
    private val LEADING_FILLERS = listOf("用", "从", "到", "转", "还", "发", "赚", "了")
    private val SPACE_REGEX = Regex("\\s+")

    /** 去掉金额 / 日期 / 账户后的剩余短语 → 备注（去掉修饰词、截断 100 字）。 */
    private fun cleanResidual(residual: String): String {
        var text = residual
        FILLER_WORDS.forEach { text = text.replace(it, " ") }
        text = text.replace("的", " ").replace(".", " ").replace("+", " ").replace("-", " ")
        text = SPACE_REGEX.replace(text, " ").trim()
        var changed = true
        while (changed && text.isNotEmpty()) {
            changed = false
            for (prefix in LEADING_FILLERS) {
                if (text.startsWith(prefix)) {
                    text = text.removePrefix(prefix).trimStart()
                    changed = true
                }
            }
        }
        while (text.endsWith("钱") || text.endsWith("了")) {
            text = text.dropLast(1).trimEnd()
        }
        return truncateCodePoints(SPACE_REGEX.replace(text, " ").trim(), MAX_NOTE_LENGTH)
    }

    private fun buildKeyword(note: String, type: TxnType): String {
        if (type == TxnType.TRANSFER) return ""
        // 关键词：去空白 + 全半角 + 小写（与分类名字归一化口径一致），最长 8 字
        val normalized = truncateCodePoints(NameNormalizer.normalize(note), MAX_KEYWORD_LENGTH)
        if (normalized.isEmpty()) return if (type == TxnType.REFUND) "退款" else ""
        return normalized
    }

    private fun resolveCategory(keyword: String, type: TxnType, context: VoiceParseContext): VoiceCategoryTarget? {
        if (type == TxnType.TRANSFER || keyword.isEmpty()) return null
        val categoryType = if (type == TxnType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
        val active = context.categories.filter { it.type == categoryType }
        val normalizedKeyword = truncateCodePoints(NameNormalizer.normalize(keyword), MAX_KEYWORD_LENGTH)
        if (normalizedKeyword.isEmpty()) return null

        // ① 个人别名优先（voice_alias）
        val alias = context.aliases.firstOrNull { NameNormalizer.normalize(it.keyword) == normalizedKeyword }
        if (alias != null) {
            active.firstOrNull { it.id == alias.categoryId }?.let {
                return VoiceCategoryTarget.Existing(it.id, it.name, it.type)
            }
        }

        // ② 精确同名（已存在未归档分类）
        active.firstOrNull { NameNormalizer.normalize(it.name) == normalizedKeyword }?.let {
            return VoiceCategoryTarget.Existing(it.id, it.name, it.type)
        }

        // ③ 同义词词典：仅当映射目标分类已存在时归入
        val ruleTarget = VoiceCategoryRules.targetFor(normalizedKeyword, categoryType)
        if (ruleTarget != null) {
            val targetName = NameNormalizer.normalize(ruleTarget)
            active.firstOrNull { NameNormalizer.normalize(it.name) == targetName }?.let {
                return VoiceCategoryTarget.Existing(it.id, it.name, it.type)
            }
        }

        // ④ 未命中任何已有分类：以清洗后的关键词自动新建同名分类
        return VoiceCategoryTarget.New(normalizedKeyword, categoryType)
    }

    private fun truncateCodePoints(text: String, max: Int): String {
        if (text.isEmpty()) return text
        if (text.codePointCount(0, text.length) <= max) return text
        return text.substring(0, text.offsetByCodePoints(0, max))
    }

    private fun maskRange(chars: CharArray, range: IntRange) {
        for (i in range) {
            if (i in chars.indices) chars[i] = ' '
        }
    }

    private fun prevNonSpaceIndex(text: String, from: Int): Int {
        var i = from
        while (i >= 0 && text[i] == ' ') i--
        return if (i >= 0 && text[i] != ' ') i else -1
    }

    private fun nextNonSpaceIndex(text: String, from: Int): Int {
        var i = from
        while (i < text.length && text[i] == ' ') i++
        return if (i < text.length) i else -1
    }

    private fun nextNonSpaceChar(text: String, from: Int): Char? {
        val index = nextNonSpaceIndex(text, from)
        return if (index >= 0) text[index] else null
    }

    private val TEN: BigDecimal = BigDecimal(10)
    private val HALF: BigDecimal = BigDecimal("0.5")

    /** 日期 + 金额解析的辅助测试入口（不对外暴露可变状态）。 */
    internal fun parseDateForTest(rawText: String, todayEpochDay: Long): Pair<Long, Boolean> {
        val text = normalizeText(rawText)
        val today = LocalDate.ofEpochDay(todayEpochDay)
        val hit = findDate(text, today)
        return if (hit == null) todayEpochDay to false else hit.epochDay to hit.adjusted
    }

    /** 金额解析的辅助测试入口。 */
    internal fun amountForTest(rawText: String): Pair<Long?, VoiceAmountIssue?> {
        val text = normalizeText(rawText)
        return when (val outcome = extractAmount(text)) {
            AmountOutcome.None -> null to VoiceAmountIssue.NO_AMOUNT
            is AmountOutcome.Multiple -> null to VoiceAmountIssue.MULTIPLE_AMOUNTS
            is AmountOutcome.Invalid -> null to VoiceAmountIssue.INVALID_AMOUNT
            is AmountOutcome.Single -> outcome.cents to null
        }
    }
}
