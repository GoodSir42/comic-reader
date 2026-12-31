package eu.kutscheid.comicreader.data

import org.junit.Assert.assertEquals
import org.junit.Test

class NaturalOrderTest {
    @Test
    fun sortsNumbersByValue() = assertEquals(
        listOf("p1.jpg", "p2.jpg", "P010.jpg", "p11.jpg"),
        listOf("p11.jpg", "P010.jpg", "p2.jpg", "p1.jpg").sortedWith(NaturalOrder),
    )

    @Test
    fun keepsOnlyVisibleImages() = assertEquals(
        listOf("c/1.png", "c/2.JPG"),
        comicPageNames(
            listOf("c/2.JPG", "ComicInfo.xml", "__MACOSX/c/1.png", "c/.hidden.jpg", "c/1.png"),
        ),
    )
}
