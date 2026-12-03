package com.deepshawn.hwcounter.ui.screens

import java.text.DecimalFormatSymbols
import java.util.Locale

internal const val maxOrderQuantity = 1_000_000L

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
    quantity !in 1..maxOrderQuantity -> "数量须为 1 至 1,000,000 股的整数"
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
