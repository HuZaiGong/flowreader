package com.flowreader.app.ui.screens.reader.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope

/**
 * Tap / double-tap detector that never consumes the initial pointer down.
 *
 * The reader wraps its paragraphs in a parent tap zone while each paragraph listens for a long
 * press to start text selection. The platform `detectTapGestures` consumes the down event, which
 * made every paragraph swallow taps before the parent saw them — the control bar could be hidden
 * by scrolling but never woken again, page taps never flipped, and long-press selection competed
 * with the parent tap detector.
 *
 * This loop only observes: taps/toggles fire on release when the gesture was not consumed by a
 * child (long press, scroll, drag), and a long press simply cancels the tap. Single taps are
 * dispatched immediately on up instead of waiting for the double-tap timeout, so page turns and
 * control toggles stay responsive. A second quick tap in the same spot still invokes
 * [onDoubleTap] instead of the second single-tap action.
 */
internal suspend fun PointerInputScope.awaitReaderTaps(
    onTap: (Offset) -> Unit,
    onDoubleTap: ((Offset) -> Boolean)? = null
) {
    val touchSlop = viewConfiguration.touchSlop
    val doubleTapMinTime = viewConfiguration.doubleTapMinTimeMillis
    val doubleTapTimeout = viewConfiguration.doubleTapTimeoutMillis
    val longPressTimeout = viewConfiguration.longPressTimeoutMillis
    var lastTapTime = 0L
    var lastTapPosition = Offset.Zero

    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        var canceled = down.isConsumed
        var released = false
        var last: PointerInputChange = down

        while (!canceled) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            last = change
            if (!change.pressed && change.previousPressed) {
                released = true
                break
            }
            if (!change.pressed) {
                canceled = true
                break
            }
            if (change.isConsumed || (change.position - down.position).getDistance() > touchSlop) {
                canceled = true
            }
        }

        val elapsed = last.uptimeMillis - down.uptimeMillis
        if (!canceled && (!released || elapsed > longPressTimeout)) {
            canceled = true
        }

        if (canceled) {
            if (released) lastTapTime = 0L
            return@awaitEachGesture
        }

        val position = last.position
        if (onDoubleTap != null) {
            val gap = last.uptimeMillis - lastTapTime
            val isDouble = lastTapTime > 0L &&
                gap in doubleTapMinTime..doubleTapTimeout &&
                (position - lastTapPosition).getDistance() <= touchSlop * 2
            if (isDouble) {
                lastTapTime = 0L
                // Returning false lets fast repeated page-zone taps keep flipping pages instead of
                // being mistaken for a double-tap settings gesture.
                if (onDoubleTap.invoke(position)) return@awaitEachGesture
                onTap(position)
                return@awaitEachGesture
            }
            lastTapTime = last.uptimeMillis
            lastTapPosition = position
        }
        onTap(position)
    }
}
