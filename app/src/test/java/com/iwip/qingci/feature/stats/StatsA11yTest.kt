package com.iwip.qingci.feature.stats

import com.iwip.qingci.domain.model.StatsBucket
import com.iwip.qingci.domain.model.StatsCategoryTotal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 统计页图表无障碍摘要规则单测（环形图前 N 项、占比换算、趋势最高柱与活跃区间数）。 */
class StatsA11yTest {

    private fun category(name: String, amount: Long, share: Float, count: Int = 1) = StatsCategoryTotal(
        categoryId = null,
        name = name,
        icon = "food",
        color = "#C2603F",
        amount = amount,
        count = count,
        share = share,
        average = if (count > 0) amount / count else 0L,
    )

    @Test
    fun topSegments_filtersNonPositive_andConvertsPercent() {
        val list = listOf(
            category("餐饮", 127800, 0.741f, 4),
            category("退款冲减", 0, 0f, 1),
            category("负净额", -500, 0f, 1),
            category("交通", 36500, 0.212f),
        )
        val top = StatsA11y.topSegments(list)
        assertEquals(2, top.size)
        assertEquals("餐饮", top[0].name)
        assertEquals(74.1f, top[0].sharePercent, 0.001f)
        assertEquals("交通", top[1].name)
        assertEquals(21.2f, top[1].sharePercent, 0.001f)
        assertEquals(2, StatsA11y.positiveCount(list))
    }

    @Test
    fun topSegments_limitsToFive_byDefault_andHandlesEdges() {
        val six = (1..6).map { category("分类$it", 100L * (7 - it), 0.1f * (7 - it)) }
        val top = StatsA11y.topSegments(six)
        assertEquals(StatsA11y.MAX_SPOKEN_CATEGORIES, top.size)
        assertEquals(listOf("分类1", "分类2", "分类3", "分类4", "分类5"), top.map { it.name })
        assertEquals(6, StatsA11y.positiveCount(six))

        assertTrue(StatsA11y.topSegments(emptyList()).isEmpty())
        assertTrue(StatsA11y.topSegments(six, limit = 0).isEmpty())
    }

    @Test
    fun peakBucketIndex_returnsFirstMax_andMinusOneWhenNoPositive() {
        assertEquals(-1, StatsA11y.peakBucketIndex(emptyList()))
        assertEquals(-1, StatsA11y.peakBucketIndex(listOf(StatsBucket(0, 0), StatsBucket(1, -5))))
        assertEquals(2, StatsA11y.peakBucketIndex(listOf(StatsBucket(0, 100), StatsBucket(1, 0), StatsBucket(2, 500))))
        // 并列最高取最靠前
        assertEquals(1, StatsA11y.peakBucketIndex(listOf(StatsBucket(0, 100), StatsBucket(1, 500), StatsBucket(2, 500))))
    }

    @Test
    fun activeBucketCount_countsOnlyPositiveAmounts() {
        val buckets = listOf(
            StatsBucket(0, 0),
            StatsBucket(1, 1200),
            StatsBucket(2, -100),
            StatsBucket(3, 50),
        )
        assertEquals(2, StatsA11y.activeBucketCount(buckets))
        assertEquals(0, StatsA11y.activeBucketCount(emptyList()))
    }
}
