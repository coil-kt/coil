package coil3.size

import android.R
import android.content.res.ColorStateList
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LightingColorFilter
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.drawable.AnimationDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import androidx.core.graphics.createBitmap
import coil3.test.utils.RobolectricTest
import coil3.test.utils.context
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import org.junit.Test
import org.robolectric.annotation.GraphicsMode

@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScaleDrawableTest : RobolectricTest() {

    @Test
    fun fitCentersWideChildInOffsetBounds() {
        val drawable = ScaleDrawable(child(20, 10))
        drawable.setBounds(10, 10, 110, 110)

        drawable.assertDraws(Rect(10, 35, 110, 85))
    }

    @Test
    fun fitScalesDownTallChildAndRespondsToBoundsChanges() {
        val drawable = ScaleDrawable(child(40, 80), Scale.FIT)
        drawable.setBounds(10, 20, 70, 60)
        drawable.assertDraws(Rect(30, 20, 50, 60))

        drawable.setBounds(0, 0, 40, 80)
        drawable.assertDraws(Rect(0, 0, 40, 80))
    }

    @Test
    fun fillCentersExcessWidthAndHeight() {
        val wide = ScaleDrawable(child(20, 10), Scale.FILL)
        wide.setBounds(40, 40, 80, 80)
        wide.assertDraws(Rect(20, 40, 100, 80))

        val tall = ScaleDrawable(child(10, 20), Scale.FILL)
        tall.setBounds(40, 40, 80, 80)
        tall.assertDraws(Rect(40, 20, 80, 100))
    }

    @Test
    fun missingIntrinsicDimensionUsesBoundsDirectly() {
        for (child in listOf(child(-1, 10), child(10, 0))) {
            val drawable = ScaleDrawable(child)
            drawable.setBounds(10, 20, 70, 60)
            assertEquals(drawable.bounds, child.bounds)
            drawable.assertDraws(drawable.bounds)
        }
    }

    @Test
    fun drawPreservesCanvasTransform() {
        val drawable = ScaleDrawable(child(10, 10))
        drawable.setBounds(20, 20, 60, 60)
        val bitmap = createBitmap(100, 100)
        val canvas = Canvas(bitmap)
        canvas.translate(10f, 10f)

        drawable.draw(canvas)
        ColorDrawable(Color.BLUE).apply { setBounds(0, 0, 1, 1) }.draw(canvas)

        assertEquals(Color.BLUE, bitmap.getPixel(10, 10))
        assertEquals(Color.TRANSPARENT, bitmap.getPixel(29, 29))
        assertEquals(Color.RED, bitmap.getPixel(30, 30))
    }

    @Test
    @Suppress("DEPRECATION")
    fun forwardsIntrinsicSizeAndDrawingProperties() {
        val child = BitmapDrawable(context.resources, createBitmap(20, 10))
        val drawable = ScaleDrawable(child)
        assertEquals(child.intrinsicWidth, drawable.intrinsicWidth)
        assertEquals(child.intrinsicHeight, drawable.intrinsicHeight)

        val filter = LightingColorFilter(Color.WHITE, 0)
        drawable.alpha = 128
        drawable.colorFilter = filter
        drawable.isFilterBitmap = false
        assertEquals(128, child.alpha)
        assertSame(filter, child.colorFilter)
        assertFalse(child.isFilterBitmap)

        child.alpha = 64
        child.isFilterBitmap = true
        assertEquals(64, drawable.alpha)
        assertEquals(child.opacity, drawable.opacity)
        assertSame(filter, drawable.colorFilter)
        assertTrue(drawable.isFilterBitmap)
    }

    @Test
    fun forwardsTintStateAndLevel() {
        val child = ColorDrawable(Color.WHITE)
        val drawable = ScaleDrawable(child)
        val pressed = intArrayOf(R.attr.state_pressed)
        drawable.setTintList(
            ColorStateList(arrayOf(pressed, intArrayOf()), intArrayOf(Color.RED, Color.BLUE)),
        )
        assertTrue(drawable.isStateful)
        drawable.state = pressed
        drawable.level = 42
        assertEquals(42, child.level)
        drawable.setBounds(0, 0, 20, 20)
        drawable.assertDraws(drawable.bounds)

        drawable.setTint(Color.BLUE)
        drawable.assertDraws(drawable.bounds, Color.BLUE)
        drawable.setTintMode(PorterDuff.Mode.DST)
        drawable.assertDraws(drawable.bounds, Color.WHITE)
        drawable.setTintBlendMode(BlendMode.SRC_IN)
        drawable.assertDraws(drawable.bounds, Color.BLUE)
    }

    @Test
    fun forwardsChildCallbacksAsTheWrapper() {
        val child = ColorDrawable()
        val drawable = ScaleDrawable(child)
        val task = Runnable {}
        val events = mutableListOf<String>()
        val callback = object : Drawable.Callback {
            override fun invalidateDrawable(who: Drawable) {
                assertSame(drawable, who)
                events += "invalidate"
            }

            override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) {
                assertSame(drawable, who)
                assertSame(task, what)
                assertEquals(42L, `when`)
                events += "schedule"
            }

            override fun unscheduleDrawable(who: Drawable, what: Runnable) {
                assertSame(drawable, who)
                assertSame(task, what)
                events += "unschedule"
            }
        }
        drawable.callback = callback

        child.invalidateSelf()
        child.scheduleSelf(task, 42L)
        child.unscheduleSelf(task)
        assertEquals(listOf("invalidate", "schedule", "unschedule"), events)
    }

    @Test
    fun animationControlsOnlyAffectAnimatableChildren() {
        val child = AnimationDrawable().apply {
            addFrame(ColorDrawable(Color.RED), 100)
            addFrame(ColorDrawable(Color.BLUE), 100)
        }
        val animated = ScaleDrawable(child)
        animated.start()
        assertTrue(child.isRunning)
        assertTrue(animated.isRunning)
        animated.stop()
        assertFalse(child.isRunning)
        assertFalse(animated.isRunning)

        val still = ScaleDrawable(ColorDrawable())
        still.start()
        assertFalse(still.isRunning)
        still.stop()
    }

    private fun child(width: Int, height: Int) = object : ColorDrawable(Color.RED) {
        override fun getIntrinsicWidth() = width
        override fun getIntrinsicHeight() = height
    }

    private fun ScaleDrawable.assertDraws(expectedBounds: Rect, color: Int = Color.RED) {
        val actual = createBitmap(120, 120)
        draw(Canvas(actual))

        val expected = createBitmap(120, 120)
        ColorDrawable(color).apply { bounds = expectedBounds }.draw(Canvas(expected))
        assertTrue(expected.sameAs(actual), "Expected color $color at $expectedBounds")
    }
}
