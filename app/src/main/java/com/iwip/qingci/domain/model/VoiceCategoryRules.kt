package com.iwip.qingci.domain.model

/**
 * 语音分类同义归并词典（方案 6.14.3 第 6 条②）：
 * 仅当关键词命中且**映射目标分类已存在**时归入已有分类；目标不存在则按关键词原名新建，不做强行归并。
 * 「买菜」等具体事项刻意不映射到「餐饮」；用户改过的对应关系由 `voice_alias` 优先覆盖本表。
 *
 * 说明：方案中规划按语言拆分 `assets/voice/<locale>/category_rules.json`；当前仅中文，先内置为纯 Kotlin 常量，
 * 待引入多语言语音时再迁移为 assets JSON（不影响解析接口）。
 */
object VoiceCategoryRules {
    private val EXPENSE: Map<String, String> = mapOf(
        "早饭" to "餐饮",
        "早餐" to "餐饮",
        "午饭" to "餐饮",
        "午餐" to "餐饮",
        "晚饭" to "餐饮",
        "晚餐" to "餐饮",
        "吃饭" to "餐饮",
        "外卖" to "餐饮",
        "夜宵" to "餐饮",
        "宵夜" to "餐饮",
        "聚餐" to "餐饮",
        "零食" to "餐饮",
        "打车" to "交通",
        "打的" to "交通",
        "滴滴" to "交通",
        "地铁" to "交通",
        "公交" to "交通",
        "高铁" to "交通",
        "火车" to "交通",
        "机票" to "交通",
        "加油" to "交通",
        "停车" to "交通",
        "话费" to "通讯",
        "流量" to "通讯",
        "宽带" to "通讯",
        "水费" to "水电",
        "电费" to "水电",
        "燃气费" to "水电",
        "煤气费" to "水电",
        "房租" to "住房",
        "物业费" to "住房",
        "买药" to "医疗",
        "看病" to "医疗",
        "挂号" to "医疗",
        "电影" to "娱乐",
        "游戏" to "娱乐",
        "书" to "学习",
        "课程" to "学习",
        "学费" to "学习",
        "衣服" to "购物",
        "鞋子" to "购物",
        "鞋" to "购物",
        "裤子" to "购物",
        "纸巾" to "日用",
        "洗发水" to "日用",
        "牙膏" to "日用",
        "红包" to "人情",
        "礼物" to "人情",
        "份子钱" to "人情",
        "酒店" to "旅行",
        "门票" to "旅行",
        "猫粮" to "宠物",
        "狗粮" to "宠物",
    )

    private val INCOME: Map<String, String> = mapOf(
        "工资" to "工资",
        "奖金" to "奖金",
        "报销" to "报销",
        "红包" to "礼金",
        "礼金" to "礼金",
        "兼职" to "兼职",
        "利息" to "投资",
        "分红" to "投资",
        "理财" to "投资",
    )

    /** 关键词（已归一化）对应的目标分类名；未命中返回 null。 */
    fun targetFor(normalizedKeyword: String, type: CategoryType): String? =
        if (type == CategoryType.INCOME) INCOME[normalizedKeyword] else EXPENSE[normalizedKeyword]
}
