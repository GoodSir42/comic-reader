package eu.kutscheid.comicreader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FeedbackTest {
    @Test
    fun fillsInTheForm() {
        assertEquals(
            "https://github.com/GoodSir42/comic-reader/issues/new?template=bug_report.yml" +
                    "&version=1.0+%2812%29&device=A%26B+Phone%2C+Android+16",
            Feedback.problemUrl("1.0 (12)", "A&B Phone, Android 16"),
        )
    }

    @Test
    fun formsExistWithTheseFields() {
        for (url in listOf(Feedback.problemUrl("1", "2"), Feedback.ideaUrl())) {
            val query = url.substringAfter('?').split('&').associate {
                it.substringBefore('=') to it.substringAfter('=')
            }
            // Unit tests run in the module's directory.
            val form = File("../.github/ISSUE_TEMPLATE", query.getValue("template")).readText()
            for (field in query.keys - "template") assertTrue(field, "    id: $field\n" in form)
        }
    }
}
