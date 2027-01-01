package eu.kutscheid.comicreader.navigation

import androidx.annotation.StringRes
import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object LibraryRoute : NavKey

@Serializable
data class FolderRoute(val treeUri: String, val documentId: String, val name: String) : NavKey

/** A dialog on top of the screen where the book was chosen. Leads to [ReaderRoute]. */
@Serializable
data class OpeningRoute(val uri: String) : NavKey

/**
 * [openedAt] tells two openings of the same book apart. Otherwise the second one would get the view
 * model of the first one while that still fades out.
 */
@Serializable
data class ReaderRoute(val uri: String, val openedAt: Long) : NavKey

@Serializable
data object SettingsRoute : NavKey

@Serializable
data object LicensesRoute : NavKey

/** What a view model asks for, once. */
sealed interface NavEvent {
    data class To(val route: NavKey) : NavEvent

    /** Replaces any book that is open or about to be, unless it is the same one. */
    data class OpenBook(val uri: String) : NavEvent

    /** Puts [route] in the place of the sender. */
    data class Replace(val route: NavKey) : NavEvent

    /** Closes the sender, and tells the user why if it was not their own choice. */
    data class Close(@param:StringRes val message: Int? = null) : NavEvent
}

private val NavKey.bookUri: String?
    get() = when (this) {
        is OpeningRoute -> uri
        is ReaderRoute -> uri
        else -> null
    }

/** Applies an [event] sent by the screen [from], which may not be the topmost one any more. */
fun MutableList<NavKey>.navigate(from: NavKey?, event: NavEvent) {
    when (event) {
        // A quick double tap must not open a screen twice.
        is NavEvent.To -> if (lastOrNull() != event.route) add(event.route)
        is NavEvent.OpenBook -> {
            if (any { it.bookUri == event.uri }) return
            removeAll { it.bookUri != null }
            add(OpeningRoute(event.uri))
        }

        is NavEvent.Replace -> {
            val index = indexOf(from)
            if (index >= 0) this[index] = event.route
        }

        is NavEvent.Close -> remove(from)
    }
}
