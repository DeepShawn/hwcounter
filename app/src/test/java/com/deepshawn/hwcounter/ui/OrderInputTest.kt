package com.deepshawn.hwcounter.ui

import com.deepshawn.hwcounter.ui.screens.estimatedOrderPrice
import com.deepshawn.hwcounter.ui.screens.formatOrderLimit
import com.deepshawn.hwcounter.ui.screens.maxOrderQuantity
import com.deepshawn.hwcounter.ui.screens.orderInputError
import com.deepshawn.hwcounter.ui.screens.parseOrderLimit
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class OrderInputTest {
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
