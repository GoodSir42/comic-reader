package eu.kutscheid.comicreader.navigation

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.NavMetadataKey
import androidx.navigation3.runtime.get
import androidx.navigation3.runtime.metadata
import androidx.navigation3.scene.OverlayScene
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope

/** Keeps the previous screen visible below entries with this [metadata], which bring a dialog. */
internal class OverlayStrategy : SceneStrategy<NavKey> {
    override fun SceneStrategyScope<NavKey>.calculateScene(
        entries: List<NavEntry<NavKey>>,
    ): Scene<NavKey>? {
        val entry = entries.lastOrNull()?.takeIf { it.metadata[Key] != null } ?: return null
        val below = entries.dropLast(1)
        return Overlay(entry, below)
    }

    private data class Overlay(
        private val entry: NavEntry<NavKey>,
        override val overlaidEntries: List<NavEntry<NavKey>>,
    ) : OverlayScene<NavKey> {
        override val key: Any = entry.contentKey
        override val entries = listOf(entry)
        override val previousEntries = overlaidEntries
        override val content: @Composable () -> Unit = { entry.Content() }
    }

    companion object {
        private object Key : NavMetadataKey<Unit>

        val metadata = metadata { put(Key, Unit) }
    }
}
