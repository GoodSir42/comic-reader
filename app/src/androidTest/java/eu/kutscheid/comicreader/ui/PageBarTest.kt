package eu.kutscheid.comicreader.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performTouchInput
import eu.kutscheid.comicreader.reader.Frame
import eu.kutscheid.comicreader.reader.Position
import eu.kutscheid.comicreader.reader.Spread
import eu.kutscheid.comicreader.reader.ViewMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PageBarTest {
    @get:Rule
    val compose = createComposeRule()

    private var frame by mutableStateOf(frame(0))
    private var goneTo by mutableIntStateOf(-1)

    private fun frame(page: Int) =
        Frame(Spread(Position(page), listOf(page)), ViewMode.PAGE, emptyList())

    private val slider
        get() = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))

    private fun shown(): Float {
        val info: ProgressBarRangeInfo =
            slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
        return info.current
    }

    @Test
    fun followsTheFingerAndStaysOnTheChosenPage() {
        compose.setContent { PageBar(frame, pageCount = 41) { goneTo = it } }

        slider.performTouchInput {
            down(percentOffset(0.05f, 0.5f))
            for (i in 1..9) moveTo(percentOffset(0.05f + i * 0.05f, 0.5f))
        }
        compose.waitForIdle()
        assertEquals(20f, shown(), 2f)

        slider.performTouchInput {
            for (i in 1..10) moveTo(percentOffset(0.5f + i * 0.05f, 0.5f))
            up()
        }
        compose.waitForIdle()
        assertEquals(40, goneTo)
        assertEquals(40f, shown(), 0f)

        frame = frame(40)
        compose.waitForIdle()
        assertEquals(40f, shown())
    }

    @Test
    fun followsPagesTurnedElsewhere() {
        compose.setContent { PageBar(frame, pageCount = 41) { goneTo = it } }
        for (page in listOf(7, 8, 3)) {
            frame = frame(page)
            compose.waitForIdle()
            assertEquals(page.toFloat(), shown())
        }
        assertTrue(goneTo == -1)
    }
}
