package com.deepshawn.hwcounter.ui.screens

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormatSymbols
import java.util.Locale

/** 按实际资金或持仓计算整股。数量沿用下单接口的 bigint 类型。 */
internal fun orderShortcuts(side: String, holding: Long, cash: Double, price: Double): List<Pair<String, Long>> {
    val covering = side == "buy" && holding < 0
    val selling = side == "sell" && holding > 0
    val available = when {
        covering || selling -> BigDecimal.valueOf(holding).abs()
        !cash.isFinite() || cash <= 0 || !price.isFinite() || price <= 0 -> BigDecimal.ZERO
        else -> {
            // 做空按两倍市值预留资金，十进制除法避免整股边界少算一股。
            val cost = BigDecimal.valueOf(price) * BigDecimal.valueOf(if (side == "buy") 1L else 2L)
            BigDecimal.valueOf(cash).divide(cost, 0, RoundingMode.DOWN)
        }
    }
    val shares = available.min(BigDecimal.valueOf(Long.MAX_VALUE)).toLong()
    if (covering) return listOf("平一半" to (shares / 2 + shares % 2), "全部平空" to shares)
    return buildList {
        add("1/4" to shares / 4)
        if (side == "buy") add("1/3" to shares / 3)
        add("1/2" to shares / 2)
        val label = when {
            selling -> "全部"
            side == "buy" -> "全仓"
            else -> "最多"
        }
        add(label to shares)
    }
}

internal fun stepOrderQuantity(quantity: Long, increase: Boolean): Long = when {
    quantity < 1 -> 1
    !increase -> (quantity - 1).coerceAtLeast(1)
    quantity == Long.MAX_VALUE -> quantity
    else -> quantity + 1
}

internal fun formatOrderLimit(price: Double): String = String.format(Locale.ROOT, "%.2f", price)

internal fun parseOrderLimit(text: String, locale: Locale = Locale.getDefault()): Double? {
    val separator = DecimalFormatSymbols.getInstance(locale).decimalSeparator
    val decimal = buildString {
        for (ch in text.trim()) {
            when {
                ch == '.' || ch == separator -> append('.')
                ch.isDigit() -> append(ch.digitToInt())
                else -> return null
            }
        }
    }
    return decimal.toDoubleOrNull()?.takeIf { it.isFinite() }
}

internal fun orderInputError(quantity: Long, limitOrder: Boolean, limit: Double?): String? = when {
    quantity < 1 -> "数量须为正整数"
    limitOrder && (limit == null || !limit.isFinite() || limit <= 0.0 || limit > 100_000.0) ->
        "限价须大于 0 且不超过 100,000"
    else -> null
}

// 已达到限价的委托按当前报价撮合，尚未达到的用限价估算。
internal fun estimatedOrderPrice(quote: Double, side: String, limit: Double?): Double = when {
    limit == null -> quote
    side == "buy" -> minOf(quote, limit)
    else -> maxOf(quote, limit)
}
