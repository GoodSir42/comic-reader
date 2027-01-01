package eu.kutscheid.comicreader.ui

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.tween
import androidx.compose.animation.splineBasedDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toRect
import androidx.compose.ui.unit.toSize
import eu.kutscheid.comicreader.reader.Frame
import eu.kutscheid.comicreader.reader.ViewMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Dims what surrounds the current panel, but keeps it visible in case detection cut something. */
private const val SURROUNDINGS_DIM = 0.85f
private const val MAX_ZOOM = 6f

/** How much of the screen height one tap scrolls; some overlap helps to keep the place. */
private const val SCREENFUL = 0.85f

/** A page's place on screen; [focus] is the part of it that is not dimmed. */
private data class Placed(val index: Int, val bitmap: Bitmap, val rect: Rect, val focus: Rect) {
    fun shifted(dx: Float, dy: Float = 0f) =
        copy(rect = rect.translate(dx, dy), focus = focus.translate(dx, dy))
}

/** A page on its way; one that is [staying] on screen also follows the scroll position. */
private class Move(val from: Placed, val to: Placed, val staying: Boolean)

/** Moves every page from its start to its end place. */
private class Transition(val mode: ViewMode, val moves: List<Move>, val end: List<Placed>) {
    val progress = Animatable(0f)
}

/**
 * Draws a [Frame] and animates to the next one: panels pan and zoom, a page that stays visible
 * glides to its new place (right to left), others slide in and out. In [ViewMode.SCROLL] going
 * forward or back first moves through the page by a screenful at a time. Panels keep clear of display
 * cutouts, whole pages use the full screen.
 */
@Composable
fun ComicCanvas(
    frame: Frame,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onToggleControls: () -> Unit,
    controlsVisible: Boolean,
    modifier: Modifier = Modifier,
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    var transition by remember { mutableStateOf<Transition?>(null) }
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val cutout = WindowInsets.displayCutout

    /** The part of the screen without display cutouts. */
    val clear = IntRect(
        cutout.getLeft(density, direction), cutout.getTop(density),
        size.width - cutout.getRight(density, direction), size.height - cutout.getBottom(density),
    )
    var laidOutFor by remember { mutableStateOf(IntSize.Zero to IntRect.Zero) }
    // Free pinch zoom on top of the automatic layout.
    var zoom by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    // Scroll position as a fraction of the page height, so it survives rotation and folding.
    var scrolledPage by rememberSaveable { mutableIntStateOf(-1) }
    var scrolled by rememberSaveable { mutableFloatStateOf(0f) }
    var enterAtBottom by remember { mutableStateOf(false) }
    var scrollJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

    // All based on the page being drawn, which is briefly behind [frame] when that changes.
    /** Height of the page being scrolled, 0 in all other modes. */
    fun pageHeight() =
        transition?.takeIf { it.mode == ViewMode.SCROLL }?.end?.single()?.rect?.height ?: 0f

    fun maxScroll() = max(0f, pageHeight() - size.height)
    fun scroll() = (scrolled * pageHeight()).coerceIn(0f, maxScroll())
    fun scrollTo(y: Float) {
        if (pageHeight() > 0f) scrolled = y.coerceIn(0f, maxScroll()) / pageHeight()
    }

    LaunchedEffect(frame, size, clear) {
        if (size == IntSize.Zero) return@LaunchedEffect
        val layout = size to clear
        val target = place(frame, size.toSize(), clear.toRect())
        scrollJob?.cancel()
        // Pages start from where they are visible now, including the scroll offset.
        val previous = transition?.run { end.map { it.shifted(0f, -scroll()) } }
        val new = if (previous == null || laidOutFor != layout) {
            Transition(frame.mode, target.map { Move(it, it, staying = true) }, target)
        } else {
            val page = target.first()
            if (frame.mode == ViewMode.SCROLL && scrolledPage != page.index) {
                val back = page.index < previous.first().index
                val overflow = max(0f, page.rect.height - size.height)
                scrolled = if (enterAtBottom && back) overflow / page.rect.height else 0f
            }
            val offset = if (frame.mode == ViewMode.SCROLL) scrolled * page.rect.height else 0f
            Transition(frame.mode, moves(previous, target, size.width.toFloat(), offset), target)
        }
        if (frame.mode == ViewMode.SCROLL && scrolledPage != frame.images[0].index) {
            if (previous == null || laidOutFor != layout) scrolled = 0f
            scrolledPage = frame.images[0].index
        }
        enterAtBottom = false
        laidOutFor = layout
        zoom = 1f
        pan = Offset.Zero
        transition = new
        new.progress.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
    }

    val turnForward by rememberUpdatedState(onNext)
    val turnBack by rememberUpdatedState(onPrevious)
    val toggle by rememberUpdatedState(onToggleControls)
    val tapOnlyHidesControls by rememberUpdatedState(controlsVisible)
    // Drags from the top or bottom edge are meant for the system bars.
    val systemGestures = WindowInsets.systemGestures
    val topEdge by rememberUpdatedState(systemGestures.getTop(density))
    val bottomEdge by rememberUpdatedState(systemGestures.getBottom(density))

    fun transform(centroid: Offset, move: Offset, factor: Float) {
        val newZoom = (zoom * factor).coerceIn(1f, MAX_ZOOM)
        val moved = centroid - (centroid - pan) * (newZoom / zoom) + move
        // What cannot be panned vertically scrolls the page instead.
        val excess = moved.y - moved.y.coerceIn(size.height * (1 - newZoom), 0f)
        scrollTo(scroll() - excess / newZoom)
        zoom = newZoom
        pan = Offset(
            moved.x.coerceIn(size.width * (1 - newZoom), 0f),
            moved.y.coerceIn(size.height * (1 - newZoom), 0f),
        )
    }

    fun scrollBy(distance: Float) {
        val start = scroll()
        scrollJob = scope.launch {
            animate(start, (start + distance).coerceIn(0f, maxScroll())) { y, _ -> scrollTo(y) }
        }
    }

    fun next() {
        if (scroll() < maxScroll() - 1f) scrollBy(size.height * SCREENFUL) else turnForward()
    }

    fun previous() {
        if (scroll() > 1f) {
            scrollBy(-size.height * SCREENFUL)
        } else {
            enterAtBottom = true
            turnBack()
        }
    }

    Canvas(
        modifier
            .onSizeChanged { size = it }
            .pointerInput(Unit) {
                val swipeDistance = 48.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val stoppedFling = scrollJob?.isActive == true
                    scrollJob?.cancel()
                    val scrolls = transition?.mode == ViewMode.SCROLL
                    val startedAtTop = scroll() <= 1f
                    val startedAtBottom = scroll() >= maxScroll() - 1f
                    val velocity = VelocityTracker()
                    var vertical = false
                    var travelled = Offset.Zero
                    var moved = false
                    var multiTouch = false
                    var cancelled: Boolean
                    val minimumEdge = 24.dp.toPx()
                    val fromSystemEdge = down.position.y < max(topEdge.toFloat(), minimumEdge) ||
                            down.position.y > size.height - max(bottomEdge.toFloat(), minimumEdge)
                    var upTime: Long
                    while (true) {
                        val event = awaitPointerEvent()
                        upTime = event.changes[0].uptimeMillis
                        if (event.changes.none { it.pressed }) {
                            // When the system takes a gesture over, e.g. to show its bars or to
                            // go back, it ends with a release that is already consumed.
                            cancelled = event.changes.any { it.isConsumed }
                            break
                        }
                        if (event.changes.count { it.pressed } > 1) multiTouch = true
                        val drag = event.calculatePan()
                        travelled += drag
                        if (!moved && travelled.getDistance() > viewConfiguration.touchSlop) {
                            moved = true
                            vertical = abs(travelled.y) > abs(travelled.x)
                        }
                        if (!multiTouch) velocity.addPointerInputChange(event.changes[0])
                        if (multiTouch || (moved && zoom > 1f)) {
                            val centroid = event.calculateCentroid(useCurrent = false)
                            if (centroid != Offset.Unspecified) {
                                transform(centroid, drag, event.calculateZoom())
                            }
                        } else if (scrolls && moved && vertical) {
                            scrollTo(scroll() - drag.y)
                        }
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                    when {
                        cancelled || multiTouch -> Unit
                        !moved -> if (!stoppedFling && upTime - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis) {
                            when {
                                tapOnlyHidesControls -> toggle()
                                down.position.x < size.width * 0.3f -> previous()
                                down.position.x > size.width * 0.7f -> next()
                                else -> toggle()
                            }
                        }

                        zoom > 1f || fromSystemEdge -> Unit
                        scrolls && vertical -> when {
                            // Pulling on past the end of the page turns it.
                            startedAtBottom && travelled.y < -swipeDistance -> turnForward()
                            startedAtTop && travelled.y > swipeDistance -> previous()
                            else -> scrollJob = scope.launch {
                                AnimationState(scroll(), -velocity.calculateVelocity().y)
                                    .animateDecay(splineBasedDecay(this@pointerInput)) {
                                        scrollTo(value)
                                        if (value < 0f || value > maxScroll()) cancelAnimation()
                                    }
                            }
                        }

                        abs(travelled.x) > swipeDistance && abs(travelled.x) > abs(travelled.y) ->
                            if (travelled.x < 0) turnForward() else turnBack()
                    }
                }
            },
    ) {
        val current = transition ?: return@Canvas
        val t = current.progress.value
        clipRect {
            withTransform({
                translate(pan.x, pan.y)
                scale(zoom, zoom, Offset.Zero)
            }) {
                for (move in current.moves) {
                    val from = move.from
                    val to = if (move.staying) move.to.shifted(0f, -scroll()) else move.to
                    drawPage(to.bitmap, lerp(from.rect, to.rect, t), lerp(from.focus, to.focus, t))
                }
            }
        }
    }
}

private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

private fun DrawScope.drawPage(bitmap: Bitmap, rect: Rect, focus: Rect) {
    drawContext.canvas.nativeCanvas.drawBitmap(
        bitmap, null, RectF(rect.left, rect.top, rect.right, rect.bottom), bitmapPaint,
    )
    fun dim(left: Float, top: Float, right: Float, bottom: Float) {
        if (right > left && bottom > top) {
            drawRect(
                Color.Black.copy(alpha = SURROUNDINGS_DIM),
                Offset(left, top), Size(right - left, bottom - top),
            )
        }
    }
    dim(rect.left, rect.top, rect.right, focus.top)
    dim(rect.left, focus.bottom, rect.right, rect.bottom)
    dim(rect.left, focus.top, focus.left, focus.bottom)
    dim(focus.right, focus.top, rect.right, focus.bottom)
}

/** [scroll] is where the new page will be scrolled to; [old] is already where it is shown. */
private fun moves(
    old: List<Placed>, new: List<Placed>, width: Float, scroll: Float,
): List<Move> {
    val forward = new.first().index >= old.first().index
    val leaving = old.filter { o -> new.none { it.index == o.index } }
    val entering = new.filter { n -> old.none { it.index == n.index } }
    // Pages of a pair travel together, just far enough to be completely off screen.
    val outBy = if (leaving.isEmpty()) 0f
    else if (forward) -leaving.maxOf { it.rect.right } else width - leaving.minOf { it.rect.left }
    val inBy = if (entering.isEmpty()) 0f
    else if (forward) width - entering.minOf { it.rect.left } else -entering.maxOf { it.rect.right }
    return leaving.map { Move(it, it.shifted(outBy), staying = false) } +
            entering.map { Move(it.shifted(inBy, -scroll), it, staying = true) } +
            new.mapNotNull { n ->
                old.find { it.index == n.index }?.let { Move(it, n, staying = true) }
            }
}

/**
 * Zooms [panel], given in pixels of its page, to fit into the [clear] part of the screen: as large as
 * possible, and in the middle of the whole [view] unless it would reach into a cutout there. Returns the
 * scale and where the page's top left corner goes.
 */
internal fun fitPanel(panel: Rect, view: Size, clear: Rect): Pair<Float, Offset> {
    val scale = min(clear.width / panel.width, clear.height / panel.height)
    fun start(length: Float, whole: Float, from: Float, to: Float) =
        ((whole - length) / 2).coerceIn(from, max(from, to - length))

    val left = start(panel.width * scale, view.width, clear.left, clear.right)
    val top = start(panel.height * scale, view.height, clear.top, clear.bottom)
    return scale to Offset(left - panel.left * scale, top - panel.top * scale)
}

private fun place(frame: Frame, view: Size, clear: Rect): List<Placed> {
    val panel = frame.panel
    if (panel != null) {
        val image = frame.images[0]
        val w = image.bitmap.width.toFloat()
        val h = image.bitmap.height.toFloat()
        val [scale, corner] = fitPanel(
            Rect(panel.left * w, panel.top * h, panel.right * w, panel.bottom * h), view, clear,
        )
        val left = corner.x
        val top = corner.y
        val rect = Rect(left, top, left + w * scale, top + h * scale)
        val focus = Rect(
            left + panel.left * w * scale, top + panel.top * h * scale,
            left + panel.right * w * scale, top + panel.bottom * h * scale,
        )
        return listOf(Placed(image.index, image.bitmap, rect, focus))
    }
    if (frame.mode == ViewMode.SCROLL) {
        val image = frame.images[0]
        val height = view.width * image.bitmap.height / image.bitmap.width
        // Starts at the top; only a page that fits completely is centred.
        val top = max(0f, (view.height - height) / 2)
        val rect = Rect(0f, top, view.width, top + height)
        return listOf(Placed(image.index, image.bitmap, rect, rect))
    }
    // Same height for all pages, touching each other like an open book.
    val aspects = frame.images.map { it.bitmap.width.toFloat() / it.bitmap.height }
    val height = min(view.height, view.width / aspects.sum())
    var x = (view.width - height * aspects.sum()) / 2
    val top = (view.height - height) / 2
    return frame.images.zip(aspects) { image, aspect ->
        val rect = Rect(x, top, x + height * aspect, top + height)
        x = rect.right
        Placed(image.index, image.bitmap, rect, rect)
    }
}

@Preview(
    name = "Panel",
    widthDp = 360,
    heightDp = 640,
    showBackground = true,
    backgroundColor = 0xFF000000
)
@Composable
private fun ComicCanvasPanelPreview() =
    ComicCanvas(PreviewData.panelFrame(), {}, {}, {}, false, Modifier.fillMaxSize())

@Preview(
    name = "Two pages",
    widthDp = 800,
    heightDp = 600,
    showBackground = true,
    backgroundColor = 0xFF000000
)
@Composable
private fun ComicCanvasTwoPagesPreview() =
    ComicCanvas(PreviewData.twoPageFrame(), {}, {}, {}, false, Modifier.fillMaxSize())
