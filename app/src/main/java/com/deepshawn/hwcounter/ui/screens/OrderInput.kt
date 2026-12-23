package com.deepshawn.hwcounter.ui.screens

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormatSymbols
import java.util.Locale

internal const val maxOrderQuantity = 1_000_000L
internal val maxOrderQuantityText = String.format(Locale.US, "%,d", maxOrderQuantity)

internal data class OrderShortcuts(val options: List<Pair<String, Long>>, val capped: Boolean)

/** 先求单笔可填的最大股数，再按比例取整。卖出持仓和平空按股数，开仓按资金。 */
internal fun orderShortcuts(side: String, holding: Long, cash: Double, price: Double): OrderShortcuts {
    val covering = side == "buy" && holding < 0
    val selling = side == "sell" && holding > 0
    val available = when {
        covering || selling -> BigDecimal.valueOf(holding).abs()
        !cash.isFinite() || cash <= 0 || !price.isFinite() || price <= 0 -> BigDecimal.ZERO
        else -> {
            // 做空按两倍市值预留资金。十进制除法避免整股边界因浮点误差少算一股。
            val cost = BigDecimal.valueOf(price) * BigDecimal.valueOf(if (side == "buy") 1L else 2L)
            BigDecimal.valueOf(cash).divide(cost, 0, RoundingMode.DOWN)
        }
    }
    val capped = available > BigDecimal.valueOf(maxOrderQuantity)
    val maximum = if (capped) maxOrderQuantity else available.toLong()
    val options = when {
        covering -> listOf(
            (if (capped) "1/2" else "平一半") to (maximum + 1) / 2,
            (if (capped) "最多" else "全部平空") to maximum,
        )
        else -> buildList {
            add("1/4" to maximum / 4)
            if (side == "buy") add("1/3" to maximum / 3)
            add("1/2" to maximum / 2)
            val label = when {
                capped -> "最多"
                selling -> "全部"
                side == "buy" -> "全仓"
                else -> "最多"
            }
            add(label to maximum)
        }
    }
    return OrderShortcuts(options, capped)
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
    quantity !in 1..maxOrderQuantity -> "数量须为 1 至 $maxOrderQuantityText 股的整数"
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
