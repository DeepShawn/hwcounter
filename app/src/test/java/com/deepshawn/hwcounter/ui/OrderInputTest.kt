package com.deepshawn.hwcounter.ui

import com.deepshawn.hwcounter.ui.screens.estimatedOrderPrice
import com.deepshawn.hwcounter.ui.screens.formatOrderLimit
import com.deepshawn.hwcounter.ui.screens.maxOrderQuantity
import com.deepshawn.hwcounter.ui.screens.orderInputError
import com.deepshawn.hwcounter.ui.screens.orderShortcuts
import com.deepshawn.hwcounter.ui.screens.parseOrderLimit
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrderInputTest {
    @Test fun largeShortSaleUsesThePerOrderLimitBeforeApplyingFractions() {
        val quick = orderShortcuts("sell", 0, 143_881_559.33, 51.51)
        assertTrue(quick.capped)
        assertEquals(listOf("1/4" to 250_000L, "1/2" to 500_000L, "最多" to 1_000_000L), quick.options)
        quick.options.forEach { (_, qty) -> assertNull(orderInputError(qty, false, null)) }
        assertNotNull(orderInputError(1_396_637, false, null))
    }

    @Test fun largeOrdersNeverOfferToCloseAnEntireOversizedPosition() {
        val buy = orderShortcuts("buy", 0, 10_000_000.0, 1.0)
        assertEquals(listOf(250_000L, 333_333L, 500_000L, maxOrderQuantity), buy.options.map { it.second })
        val sell = orderShortcuts("sell", Long.MAX_VALUE, 0.0, 1.0)
        val cover = orderShortcuts("buy", Long.MIN_VALUE, 0.0, 1.0)
        assertEquals(listOf("1/2" to 500_000L, "最多" to maxOrderQuantity), cover.options)
        for (quick in listOf(buy, sell, cover)) {
            assertTrue(quick.capped)
            assertEquals("最多" to maxOrderQuantity, quick.options.last())
            quick.options.forEach { (_, qty) -> assertNull(orderInputError(qty, true, 1.0)) }
        }
    }

    @Test fun ordinaryOrdersStillRespectHoldingsCashAndMargin() {
        assertEquals(listOf("平一半" to 3L, "全部平空" to 5L), orderShortcuts("buy", -5, 0.0, 10.0).options)
        assertEquals("全部" to 5L, orderShortcuts("sell", 5, 0.0, 10.0).options.last())
        assertEquals("全仓" to 29L, orderShortcuts("buy", 0, 29.29, 1.01).options.last())
        assertEquals("最多" to 14L, orderShortcuts("sell", -5, 29.29, 1.01).options.last())
        assertTrue(orderShortcuts("sell", 0, 19.99, 10.0).options.all { it.second == 0L })
        assertTrue(orderShortcuts("buy", 0, -1.0, 1.0).options.all { it.second == 0L })
        assertTrue(orderShortcuts("buy", 0, 100.0, Double.NaN).options.all { it.second == 0L })
    }

    @Test fun changingTheLimitPriceRecalculatesTheCap() {
        fun sellAt(limit: Double) = orderShortcuts("sell", 0, 20_000_000.0, estimatedOrderPrice(5.0, "sell", limit))
        assertTrue(sellAt(4.0).capped)
        assertFalse(sellAt(10.0).capped)
        assertEquals(maxOrderQuantity, sellAt(10.0).options.last().second)
        assertEquals(500_000L, sellAt(20.0).options.last().second)
    }

    @Test fun limitAcceptsLocalDecimalsAndThePrefilledPrice() {
        assertEquals(2.5, parseOrderLimit("2,50", Locale.GERMANY)!!, 0.0)
        assertEquals(2.5, parseOrderLimit("٢٫٥٠", Locale.forLanguageTag("ar-EG"))!!, 0.0)
        assertEquals(2.5, parseOrderLimit(formatOrderLimit(2.5), Locale.GERMANY)!!, 0.0)
        listOf("1,000.00", "2,5,0", "-2.5", "NaN", "Infinity", "1e4").forEach {
            assertNull(parseOrderLimit(it, Locale.GERMANY))
        }
    }

    @Test fun boundsMatchTheOrderRpcAndOnlyApplyToTheSelectedOrderType() {
        assertNull(orderInputError(1, false, null))
        assertNull(orderInputError(maxOrderQuantity, true, 100_000.0))
        for (quantity in listOf(0L, -1L, maxOrderQuantity + 1)) {
            assertNotNull(orderInputError(quantity, false, null))
        }
        for (limit in listOf(null, 0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY, 100_000.01)) {
            assertNotNull(orderInputError(10, true, limit))
            assertNull(orderInputError(10, false, limit))
        }
    }

    @Test fun marketableLimitsUseTheQuoteAndPendingOrdersUseTheLimit() {
        assertEquals(10.0, estimatedOrderPrice(10.0, "buy", null), 0.0)
        assertEquals(10.0, estimatedOrderPrice(10.0, "buy", 12.0), 0.0)
        assertEquals(8.0, estimatedOrderPrice(10.0, "buy", 8.0), 0.0)
        assertEquals(10.0, estimatedOrderPrice(10.0, "sell", 8.0), 0.0)
        assertEquals(12.0, estimatedOrderPrice(10.0, "sell", 12.0), 0.0)
    }
}
