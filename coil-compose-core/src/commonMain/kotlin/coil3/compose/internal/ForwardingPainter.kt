package coil3.compose.internal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.DefaultAlpha
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter

/**
 * Return a [ForwardingPainter] that draws the latest non-null [painter].
 *
 * The returned instance is stable across recompositions so it can be stored in
 * [coil3.compose.AsyncImagePainter.State] without changing the state when [painter] changes.
 */
@Composable
internal fun rememberForwardingPainter(painter: Painter?): ForwardingPainter {
    // Hold the painter in a holder so the composition doesn't dispatch remember events to it.
    // AsyncImagePainter dispatches them when it starts and stops drawing it.
    val forwardingPainter = remember { PainterHolder(ForwardingPainter(painter)) }.value
    SideEffect { forwardingPainter.painter = painter }
    return forwardingPainter
}

/**
 * A [Painter] that draws the last non-null [painter], which can be swapped without creating a
 * new painter.
 */
internal class ForwardingPainter(
    painter: Painter?,
) : Painter(), RememberObserver {
    private var delegate: Painter? by mutableStateOf(painter)
    private var alpha: Float = DefaultAlpha
    private var colorFilter: ColorFilter? = null
    private var isRemembered = false

    /**
     * The latest painter. If it's set to `null` the previous painter continues to be drawn so
     * states that already use this painter don't change.
     */
    var painter: Painter? = painter
        set(value) {
            field = value
            if (value != null) {
                updateDelegate(value)
            }
        }

    private fun updateDelegate(value: Painter) {
        val previous = delegate
        if (previous == value) return
        delegate = value

        // Forget the old painter and remember the new one if we're currently being drawn.
        if (isRemembered) {
            (previous as? RememberObserver)?.onForgotten()
            (value as? RememberObserver)?.onRemembered()
        }
    }

    override val intrinsicSize: Size
        get() = delegate?.intrinsicSize ?: Size.Unspecified

    override fun DrawScope.onDraw() {
        delegate?.apply { draw(size, alpha, colorFilter) }
    }

    override fun applyAlpha(alpha: Float): Boolean {
        this.alpha = alpha
        return true
    }

    override fun applyColorFilter(colorFilter: ColorFilter?): Boolean {
        this.colorFilter = colorFilter
        return true
    }

    override fun onRemembered() {
        isRemembered = true
        (delegate as? RememberObserver)?.onRemembered()
    }

    override fun onForgotten() {
        isRemembered = false
        (delegate as? RememberObserver)?.onForgotten()
    }

    override fun onAbandoned() {
        isRemembered = false
        (delegate as? RememberObserver)?.onAbandoned()
    }
}

private class PainterHolder(val value: ForwardingPainter)
