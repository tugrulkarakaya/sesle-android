package app.sesle

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.sesle.speech.Draft
import app.sesle.speech.DraftPair
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "tr-w320dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DraftReviewTest {
    private fun View.checkBounds() {
        if (visibility != View.VISIBLE) return
        if (isClickable) {
            assertTrue("Small action: $contentDescription", width >= context.dp(48) && height >= context.dp(48))
        }
        if (this is TextView) {
            assertTrue("Clipped: $text", layout != null && layout.height <= height)
            for (i in 0 until layout.lineCount) assertEquals("Ellipsis in $text", 0, layout.getEllipsisCount(i))
        }
        if (this is ViewGroup) for (index in 0 until childCount) {
            val item = getChildAt(index)
            assertTrue("Outside parent: ${item.contentDescription}", item.left >= 0 && item.right <= width)
            item.checkBounds()
        }
    }

    @Test fun localizedTwoLanguageActionsFitCompactPhones() {
        val original = RuntimeEnvironment.getFontScale()
        try {
            RuntimeEnvironment.setFontScale(1.3f)
            val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
            try {
                val home = controller.get()
                fun translated(tag: String) = home.createConfigurationContext(
                    android.content.res.Configuration(home.resources.configuration).apply {
                        setLocale(Locale.forLanguageTag(tag))
                    })
                val pair = DraftPair(Draft("tr", translated("tr").getString(R.string.personal_formal_example)),
                    Draft("en", translated("en").getString(R.string.personal_formal_example)))
                for (language in listOf("en", "es", "fr", "pt", "de", "tr")) {
                    val context = translated(language)
                    val draft = WritingDraft(context, pair)
                    val review = context.draftReview(draft, {}, {}, onInsert = {}, overlay = true)
                    val width = home.dp(304)
                    review.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                    review.layout(0, 0, width, review.measuredHeight)
                    val bitmap = Bitmap.createBitmap(width, review.height, Bitmap.Config.ARGB_8888)
                    try {
                        review.draw(Canvas(bitmap))
                        val file = File("build/test-screens/draft-$language.png")
                        file.parentFile?.mkdirs()
                        file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                    } finally { bitmap.recycle() }
                    review.checkBounds()
                }
            } finally { controller.pause().stop().destroy() }
        } finally { RuntimeEnvironment.setFontScale(original) }
    }
}
