package app.sesle

import android.view.View
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BubblePolicyTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Test fun pauseSurvivesRecreationExpiresAndCanBeEndedEarly() {
        val now = 5_000_000L
        BubblePolicy(context).snooze(now)
        val options = BubblePolicy(context)
        assertEquals(1L, options.remaining(now + 599_999L))
        assertEquals(0L, options.remaining(now + 600_000L))
        options.snooze(now)
        options.resume()
        assertEquals(0L, BubblePolicy(context).remaining(now + 1000L))
    }

    @Test fun exclusionsAreExplicitLocalAndIndependentOfFinancialProtection() {
        val policy = BubblePolicy(context)
        assertTrue(policy.keyboardRequired)
        assertTrue(policy.exclusions.isEmpty())
        assertFalse(policy.blocked("example.notes"))
        policy.hide("example.notes")
        val restored = BubblePolicy(context)
        assertTrue(restored.blocked("example.notes"))
        assertFalse(restored.blocked("example.notes.pro"))
        assertTrue(restored.blocked("com.revolut.revolut"))
        restored.restore("example.notes")
        restored.restore("com.revolut.revolut")
        assertFalse(restored.blocked("example.notes"))
        assertTrue(restored.blocked("com.revolut.revolut"))
        assertTrue(restored.exclusions.isEmpty())
    }

    @Test fun motionBeforeLongPressDragsButMotionDuringHoldCancels() {
        val drag = BubbleGesture(8f, 75f)
        assertEquals(BubbleGesture.State.PRESS, drag.move(6f))
        assertEquals(BubbleGesture.State.DRAG, drag.move(9f))
        assertFalse(drag.hold())
        assertEquals(BubbleGesture.State.DRAG, drag.move(0f))
        val hold = BubbleGesture(8f, 75f)
        assertTrue(hold.hold())
        assertEquals(BubbleGesture.State.HOLD, hold.move(55f))
        assertEquals(BubbleGesture.State.CANCEL, hold.move(76f))
        assertEquals(BubbleGesture.State.CANCEL, hold.move(0f))
        assertFalse(hold.hold())
    }

    @Test fun holdPreservesTheOriginalTouchTargetOnEitherSide() {
        for (left in listOf(false, true)) {
            for (copy in listOf(false, true)) {
                val bar = OverlayBar(context, left)
                val mic = if (copy) bar.ready(null, {}, {}, {}) else bar.idle {}
                bar.holding(mic)
                bar.sample(15, .65f)
                bar.measure(View.MeasureSpec.makeMeasureSpec(context.dp(280), View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                bar.layout(0, 0, bar.measuredWidth, bar.measuredHeight)
                assertTrue(bar.holding)
                assertFalse(bar.isIdle)
                assertSame(bar, mic.parent)
                assertSame(mic, bar.getChildAt(if (left) 0 else bar.childCount - 1))
                assertEquals(2, bar.childCount)
                assertTrue(mic.width >= context.dp(48))
            }
        }
    }
}
