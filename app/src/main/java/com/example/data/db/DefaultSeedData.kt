package com.example.data.db

import com.example.core.DateTimeUtil
import com.example.core.UuidV7

object DefaultSeedData {
    fun buildDefaultAccounts(nowIso: String): List<AccountEntity> = listOf(
        AccountEntity(
            id = UuidV7.generate(),
            name = "微信钱包",
            type = AccountType.EWALLET,
            initialBalance = 0L,
            includeInAssets = true,
            sortOrder = 1,
            createdAt = nowIso,
            updatedAt = nowIso,
        ),
        AccountEntity(
            id = UuidV7.generate(),
            name = "支付宝",
            type = AccountType.EWALLET,
            initialBalance = 0L,
            includeInAssets = true,
            sortOrder = 2,
            createdAt = nowIso,
            updatedAt = nowIso,
        ),
        AccountEntity(
            id = UuidV7.generate(),
            name = "储蓄卡",
            type = AccountType.DEBIT_CARD,
            initialBalance = 0L,
            includeInAssets = true,
            sortOrder = 3,
            createdAt = nowIso,
            updatedAt = nowIso,
        ),
        AccountEntity(
            id = UuidV7.generate(),
            name = "信用卡",
            type = AccountType.CREDIT_CARD,
            initialBalance = 0L,
            includeInAssets = true,
            sortOrder = 4,
            createdAt = nowIso,
            updatedAt = nowIso,
        ),
        AccountEntity(
            id = UuidV7.generate(),
            name = "现金",
            type = AccountType.CASH,
            initialBalance = 0L,
            includeInAssets = true,
            sortOrder = 5,
            createdAt = nowIso,
            updatedAt = nowIso,
        ),
    )

    fun buildDefaultCategories(nowIso: String): List<CategoryEntity> {
        val list = mutableListOf<CategoryEntity>()
        var order = 1

        fun addGroup(
            name: String,
            type: String,
            icon: String,
            color: String,
            children: List<Pair<String, String>>,
        ) {
            val parentId = UuidV7.generate()
            list += CategoryEntity(
                id = parentId,
                name = name,
                parentId = null,
                type = type,
                icon = icon,
                color = color,
                sortOrder = order++,
                createdAt = nowIso,
                updatedAt = nowIso,
            )
            children.forEach { (childName, childIcon) ->
                list += CategoryEntity(
                    id = UuidV7.generate(),
                    name = childName,
                    parentId = parentId,
                    type = type,
                    icon = childIcon,
                    color = color,
                    sortOrder = order++,
                    createdAt = nowIso,
                    updatedAt = nowIso,
                )
            }
        }

        // Expense categories (1st & 2nd level — keep L1 concise, L2 granular)
        addGroup(
            name = "餐饮",
            type = TxType.EXPENSE,
            icon = "restaurant",
            color = "#E06C4E",
            children = listOf(
                "三餐" to "lunch_dining",
                "早餐" to "lunch_dining",
                "午餐" to "lunch_dining",
                "晚餐" to "lunch_dining",
                "夜宵" to "bakery_dining",
                "外卖" to "lunch_dining",
                "买菜做饭" to "shopping_cart",
                "咖啡奶茶" to "local_cafe",
                "水果零食" to "bakery_dining",
                "请客聚餐" to "liquor",
            ),
        )
        addGroup(
            name = "交通",
            type = TxType.EXPENSE,
            icon = "directions_car",
            color = "#3B82F6",
            children = listOf(
                "地铁公交" to "directions_subway",
                "打车" to "local_taxi",
                "加油充电" to "local_gas_station",
                "加油停车" to "local_gas_station",
                "停车费" to "local_gas_station",
                "高速过路" to "directions_car",
                "保养维修" to "directions_car",
                "高铁机票" to "flight",
            ),
        )
        addGroup(
            name = "购物",
            type = TxType.EXPENSE,
            icon = "shopping_bag",
            color = "#EC4899",
            children = listOf(
                "日用百货" to "shopping_cart",
                "服饰美妆" to "checkroom",
                "服饰鞋包" to "checkroom",
                "美妆护肤" to "checkroom",
                "数码家电" to "devices",
                "家居软装" to "home",
            ),
        )
        addGroup(
            name = "居住",
            type = TxType.EXPENSE,
            icon = "home",
            color = "#8B5CF6",
            children = listOf(
                "房租物业" to "apartment",
                "房租" to "apartment",
                "房贷" to "home",
                "物业费" to "apartment",
                "水电燃气" to "bolt",
                "话费网费" to "wifi",
                "维修家政" to "home",
            ),
        )
        addGroup(
            name = "娱乐",
            type = TxType.EXPENSE,
            icon = "movie",
            color = "#F59E0B",
            children = listOf(
                "电影演出" to "theaters",
                "软件会员" to "devices",
                "游戏会员" to "sports_esports",
                "运动健身" to "health_and_safety",
                "旅行度假" to "luggage",
            ),
        )
        addGroup(
            name = "医疗",
            type = TxType.EXPENSE,
            icon = "local_hospital",
            color = "#10B981",
            children = listOf(
                "看病买药" to "medication",
                "体检保健" to "health_and_safety",
                "商业保险" to "health_and_safety",
            ),
        )
        addGroup(
            name = "教育",
            type = TxType.EXPENSE,
            icon = "school",
            color = "#0EA5E9",
            children = listOf(
                "书籍资料" to "menu_book",
                "课程培训" to "cast_for_education",
            ),
        )
        addGroup(
            name = "人情",
            type = TxType.EXPENSE,
            icon = "card_giftcard",
            color = "#EF4444",
            children = listOf(
                "红包礼金" to "redeem",
                "孝敬长辈" to "favorite",
            ),
        )
        addGroup(
            name = "宠物",
            type = TxType.EXPENSE,
            icon = "favorite",
            color = "#F97316",
            children = listOf(
                "粮油用品" to "shopping_bag",
                "医疗洗护" to "local_hospital",
            ),
        )
        addGroup(
            name = "其他支出",
            type = TxType.EXPENSE,
            icon = "category",
            color = "#64748B",
            children = listOf(
                "税费手续费" to "receipt_long",
            ),
        )

        // Income categories
        addGroup(
            name = "工资",
            type = TxType.INCOME,
            icon = "payments",
            color = "#15803D",
            children = listOf(
                "基本工资" to "account_balance_wallet",
                "加班补贴" to "schedule",
            ),
        )
        addGroup(
            name = "奖金",
            type = TxType.INCOME,
            icon = "emoji_events",
            color = "#D97706",
            children = emptyList(),
        )
        addGroup(
            name = "理财收益",
            type = TxType.INCOME,
            icon = "trending_up",
            color = "#0D9488",
            children = listOf(
                "基金利息" to "savings",
                "分红收益" to "candlestick_chart",
            ),
        )
        addGroup(
            name = "兼职副业",
            type = TxType.INCOME,
            icon = "work",
            color = "#2563EB",
            children = emptyList(),
        )
        addGroup(
            name = "其他收入",
            type = TxType.INCOME,
            icon = "add_card",
            color = "#64748B",
            children = listOf(
                "报销退款" to "receipt_long",
                "礼金红包" to "redeem",
            ),
        )

        return list
    }

    fun buildDefaultTags(nowIso: String): List<TagEntity> = listOf(
        TagEntity(UuidV7.generate(), "刚需", "#1B5E4A", nowIso, nowIso),
        TagEntity(UuidV7.generate(), "可报销", "#2563EB", nowIso, nowIso),
        TagEntity(UuidV7.generate(), "聚餐", "#E06C4E", nowIso, nowIso),
        TagEntity(UuidV7.generate(), "网购", "#EC4899", nowIso, nowIso),
        TagEntity(UuidV7.generate(), "优惠减免", "#D97706", nowIso, nowIso),
    )

    fun buildDefaultTemplates(
        nowIso: String,
        accounts: List<AccountEntity>,
        categories: List<CategoryEntity>,
    ): List<QuickTemplateEntity> {
        val wx = accounts.firstOrNull { it.name.contains("微信") } ?: accounts.firstOrNull() ?: return emptyList()
        val ali = accounts.firstOrNull { it.name.contains("支付宝") } ?: wx
        val coffeeCat = categories.firstOrNull { it.name == "咖啡奶茶" }
            ?: categories.firstOrNull { it.type == TxType.EXPENSE }
        val mealCat = categories.firstOrNull { it.name == "三餐" }
            ?: categories.firstOrNull { it.type == TxType.EXPENSE }
        val transitCat = categories.firstOrNull { it.name == "地铁公交" }
            ?: categories.firstOrNull { it.type == TxType.EXPENSE }

        return listOf(
            QuickTemplateEntity(
                id = UuidV7.generate(),
                name = "早咖啡",
                type = TxType.EXPENSE,
                amount = 1800L,
                accountId = wx.id,
                categoryId = coffeeCat?.id,
                merchant = "咖啡店",
                sortOrder = 1,
                createdAt = nowIso,
                updatedAt = nowIso,
            ),
            QuickTemplateEntity(
                id = UuidV7.generate(),
                name = "工作餐",
                type = TxType.EXPENSE,
                amount = 2500L,
                accountId = wx.id,
                categoryId = mealCat?.id,
                merchant = "午餐",
                sortOrder = 2,
                createdAt = nowIso,
                updatedAt = nowIso,
            ),
            QuickTemplateEntity(
                id = UuidV7.generate(),
                name = "地铁通勤",
                type = TxType.EXPENSE,
                amount = 400L,
                accountId = ali.id,
                categoryId = transitCat?.id,
                merchant = "地铁",
                sortOrder = 3,
                createdAt = nowIso,
                updatedAt = nowIso,
            ),
        )
    }

    fun buildInitialMeta(nowIso: String = DateTimeUtil.nowUtcIso()): AppMetaEntity = AppMetaEntity(
        id = 1,
        schemaVersion = SCHEMA_VERSION,
        protocolVersion = PROTOCOL_VERSION,
        deviceId = UuidV7.generate(),
        updatedAt = nowIso,
    )

    const val SCHEMA_VERSION = 4
    const val PROTOCOL_VERSION = 1
}
