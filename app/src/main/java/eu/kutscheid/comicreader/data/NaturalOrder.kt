package eu.kutscheid.comicreader.data

/** Compares digit runs by value, so "page2" sorts before "page10". Case-insensitive. */
object NaturalOrder : Comparator<String> {
    override fun compare(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            if (a[i].isAsciiDigit() && b[j].isAsciiDigit()) {
                val startA = i
                val startB = j
                while (i < a.length && a[i].isAsciiDigit()) i++
                while (j < b.length && b[j].isAsciiDigit()) j++
                val x = a.substring(startA, i).trimStart('0')
                val y = b.substring(startB, j).trimStart('0')
                val c = if (x.length != y.length) x.length - y.length else x.compareTo(y)
                if (c != 0) return c
            } else {
                val c = a[i].lowercaseChar().compareTo(b[j].lowercaseChar())
                if (c != 0) return c
                i++
                j++
            }
        }
        val rest = (a.length - i) - (b.length - j)
        return if (rest != 0) rest else a.compareTo(b)
    }

    private fun Char.isAsciiDigit() = this in '0'..'9'
}

private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "avif", "heic")

/** Image entries of a comic archive in reading order, without macOS metadata or hidden files. */
fun comicPageNames(entryNames: List<String>): List<String> = entryNames
    .filter { name ->
        val file = name.substringAfterLast('/')
        file.substringAfterLast('.', "").lowercase() in imageExtensions &&
                !file.startsWith(".") && !name.startsWith("__MACOSX")
    }
    .sortedWith(NaturalOrder)
