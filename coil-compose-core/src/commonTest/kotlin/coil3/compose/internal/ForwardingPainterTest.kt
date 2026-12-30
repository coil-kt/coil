package coil3.compose.internal

import androidx.compose.runtime.RememberObserver
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ForwardingPainterTest {

    @Test
    fun intrinsicSizeFollowsTheDelegate() {
        val painter = ForwardingPainter(FakePainter(Size(10f, 20f)))
        assertEquals(Size(10f, 20f), painter.intrinsicSize)

        painter.painter = FakePainter(Size(30f, 40f))
        assertEquals(Size(30f, 40f), painter.intrinsicSize)

        painter.painter = null
        // The previous painter is still drawn.
        assertEquals(Size(30f, 40f), painter.intrinsicSize)
        assertNull(painter.painter)
    }

    @Test
    fun noPainterHasNoIntrinsicSize() {
        val painter = ForwardingPainter(null)
        assertEquals(Size.Unspecified, painter.intrinsicSize)
    }

    @Test
    fun settingNullWhileRememberedDoesNotForgetTheDrawnPainter() {
        val delegate = FakePainter()
        val painter = ForwardingPainter(delegate)
        painter.onRemembered()

        painter.painter = null

        assertEquals(0, delegate.forgottenCount)
        painter.onForgotten()
        assertEquals(1, delegate.forgottenCount)
    }

    @Test
    fun rememberEventsAreForwardedToTheDelegate() {
        val delegate = FakePainter()
        val painter = ForwardingPainter(delegate)

        painter.onRemembered()
        assertEquals(1, delegate.rememberedCount)

        painter.onForgotten()
        assertEquals(1, delegate.forgottenCount)
    }

    @Test
    fun swappingTheDelegateWhileRememberedForgetsTheOldOne() {
        val first = FakePainter()
        val second = FakePainter()
        val painter = ForwardingPainter(first)
        painter.onRemembered()

        painter.painter = second

        assertEquals(1, first.forgottenCount)
        assertEquals(1, second.rememberedCount)
    }

    @Test
    fun swappingTheDelegateWhileNotRememberedDoesNothing() {
        val first = FakePainter()
        val second = FakePainter()
        val painter = ForwardingPainter(first)

        painter.painter = second

        assertEquals(0, first.forgottenCount)
        assertEquals(0, second.rememberedCount)
    }

    @Test
    fun settingTheSameDelegateDoesNothing() {
        val delegate = FakePainter()
        val painter = ForwardingPainter(delegate)
        painter.onRemembered()

        painter.painter = delegate

        assertEquals(1, delegate.rememberedCount)
        assertEquals(0, delegate.forgottenCount)
    }

    private class FakePainter(
        override val intrinsicSize: Size = Size.Unspecified,
    ) : Painter(), RememberObserver {
        var rememberedCount = 0
        var forgottenCount = 0

        override fun DrawScope.onDraw() {}
        override fun onRemembered() { rememberedCount++ }
        override fun onForgotten() { forgottenCount++ }
        override fun onAbandoned() {}
    }
}
