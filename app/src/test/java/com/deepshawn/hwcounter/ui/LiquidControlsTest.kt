package com.deepshawn.hwcounter.ui

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.deepshawn.hwcounter.ui.liquid.LiquidMenuPosition
import com.deepshawn.hwcounter.ui.liquid.snapSliderValue
import org.junit.Assert.assertEquals
import org.junit.Test

class LiquidControlsTest {
    @Test fun popupPrefersTheSpaceAboveAnAnchorNearTheBottomEdge() {
        val position = LiquidMenuPosition(margin = 8, gap = 5)
        val anchor = IntRect(365, 730, 385, 760)
        val actual = position.calculatePosition(anchor, IntSize(390, 800), LayoutDirection.Ltr, IntSize(216, 312))
        assertEquals(IntOffset(166, 413), actual)
    }

    @Test fun popupAlignsTheStartOfRtlAnchorAndStaysInsideTheWindow() {
        val position = LiquidMenuPosition(margin = 8, gap = 5)
        val anchor = IntRect(24, 40, 68, 80)
        val actual = position.calculatePosition(anchor, IntSize(390, 800), LayoutDirection.Rtl, IntSize(210, 224))
        assertEquals(IntOffset(24, 85), actual)
    }

    @Test fun sliderClampsAndSnapsAcrossNonZeroRanges() {
        val range = 2f..10f
        assertEquals(2f, snapSliderValue(-1f, range, steps = 7))
        assertEquals(10f, snapSliderValue(11f, range, steps = 7))
        assertEquals(6f, snapSliderValue(5.5f, range, steps = 7))
        assertEquals(5.5f, snapSliderValue(5.5f, range, steps = 0))
    }
}
