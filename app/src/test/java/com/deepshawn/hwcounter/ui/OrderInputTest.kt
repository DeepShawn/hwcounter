package com.deepshawn.hwcounter.ui

import com.deepshawn.hwcounter.ui.screens.estimatedOrderPrice
import com.deepshawn.hwcounter.ui.screens.formatOrderLimit
import com.deepshawn.hwcounter.ui.screens.stepOrderQuantity
import com.deepshawn.hwcounter.ui.screens.orderInputError
import com.deepshawn.hwcounter.ui.screens.orderShortcuts
import com.deepshawn.hwcounter.ui.screens.parseOrderLimit
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrderInputTest {
    @Test fun largeShortSaleUsesActualCashAndMarginForAllFractions() {
        val quick = orderShortcuts("sell", 0, 143_881_559.33, 51.51)
        assertEquals(listOf("1/4" to 349_159L, "1/2" to 698_318L, "最多" to 1_396_637L), quick)
        assertEquals("全仓" to 2_793_274L, orderShortcuts("buy", 0, 143_881_559.33, 51.51).last())
        quick.forEach { (_, qty) -> assertNull(orderInputError(qty, false, null)) }
    }

    @Test fun largeOrdersCanBuySellAndCoverInOneOrder() {
        val buy = orderShortcuts("buy", 0, 10_000_000.0, 1.0)
        assertEquals(listOf(2_500_000L, 3_333_333L, 5_000_000L, 10_000_000L), buy.map { it.second })
        assertEquals("全部" to 1_500_001L, orderShortcuts("sell", 1_500_001, 0.0, 1.0).last())
        val cover = orderShortcuts("buy", -1_500_001, 0.0, 1.0)
        assertEquals(listOf("平一半" to 750_001L, "全部平空" to 1_500_001L), cover)
        val large = orderShortcuts("buy", -Long.MAX_VALUE, 0.0, 1.0)
        assertEquals(Long.MAX_VALUE / 2 + 1, large.first().second)
        assertEquals(Long.MAX_VALUE, large.last().second)
    }

    @Test fun stepperCrossesOneMillionWithoutWrappingAtNumericBoundaries() {
        assertEquals(1_000_001L, stepOrderQuantity(1_000_000, true))
        assertEquals(1_396_636L, stepOrderQuantity(1_396_637, false))
        assertEquals(1L, stepOrderQuantity(1, false))
        assertEquals(1L, stepOrderQuantity(Long.MIN_VALUE, false))
        assertEquals(Long.MAX_VALUE, stepOrderQuantity(Long.MAX_VALUE, true))
    }

    @Test fun ordinaryOrdersStillRespectHoldingsCashAndMargin() {
        assertEquals(listOf("平一半" to 3L, "全部平空" to 5L), orderShortcuts("buy", -5, 0.0, 10.0))
        assertEquals("全部" to 5L, orderShortcuts("sell", 5, 0.0, 10.0).last())
        assertEquals("全仓" to 29L, orderShortcuts("buy", 0, 29.29, 1.01).last())
        assertEquals("最多" to 14L, orderShortcuts("sell", -5, 29.29, 1.01).last())
        assertTrue(orderShortcuts("sell", 0, 19.99, 10.0).all { it.second == 0L })
        assertTrue(orderShortcuts("buy", 0, -1.0, 1.0).all { it.second == 0L })
        assertTrue(orderShortcuts("buy", 0, 100.0, Double.NaN).all { it.second == 0L })
    }

    @Test fun changingTheLimitPriceRecalculatesTheAffordableQuantity() {
        fun sellAt(limit: Double) = orderShortcuts("sell", 0, 20_000_000.0, estimatedOrderPrice(5.0, "sell", limit))
        assertEquals(2_000_000L, sellAt(4.0).last().second)
        assertEquals(1_000_000L, sellAt(10.0).last().second)
        assertEquals(500_000L, sellAt(20.0).last().second)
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
        assertNull(orderInputError(1_000_001, true, 100_000.0))
        assertNull(orderInputError(Long.MAX_VALUE, false, null))
        for (quantity in listOf(0L, -1L, Long.MIN_VALUE)) {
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
