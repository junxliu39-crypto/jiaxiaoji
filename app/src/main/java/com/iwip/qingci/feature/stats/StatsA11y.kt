package com.iwip.qingci.feature.stats

import com.iwip.qingci.domain.model.StatsBucket
import com.iwip.qingci.domain.model.StatsCategoryTotal

/**
 * 统计页图表无障碍摘要规则（纯 JVM，便于单测，方案 9.4）：
 * 环形图与趋势柱是无文字节点的 Canvas，用文字摘要向 TalkBack 提供等价信息。
 */
internal object StatsA11y {
    const val MAX_SPOKEN_CATEGORIES = 5

    data class Segment(val name: String, val sharePercent: Float)

    /** 实际绘入环形图的分类数（金额与占比均为正）。 */
    fun positiveCount(categories: List<StatsCategoryTotal>): Int =
        categories.count { it.amount > 0 && it.share > 0f }

    /** 取金额 / 占比为正的前 [limit] 个分类，保持排行顺序；占比换算为百分数。 */
    fun topSegments(categories: List<StatsCategoryTotal>, limit: Int = MAX_SPOKEN_CATEGORIES): List<Segment> {
        if (limit <= 0) return emptyList()
        return categories.asSequence()
            .filter { it.amount > 0 && it.share > 0f }
            .take(limit)
            .map { Segment(it.name, it.share * 100f) }
            .toList()
    }

    /** 趋势柱最高柱的下标；全为 0 / 负数或空列表返回 -1（并列取最靠前的一个）。 */
    fun peakBucketIndex(buckets: List<StatsBucket>): Int {
        var best = -1
        var bestAmount = 0L
        buckets.forEachIndexed { index, bucket ->
            if (bucket.amount > bestAmount) {
                bestAmount = bucket.amount
                best = index
            }
        }
        return best
    }

    /** 金额为正的区间数（日 / 月）。 */
    fun activeBucketCount(buckets: List<StatsBucket>): Int = buckets.count { it.amount > 0L }
}
