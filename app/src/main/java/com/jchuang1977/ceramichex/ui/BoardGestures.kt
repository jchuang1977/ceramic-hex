package com.jchuang1977.ceramichex.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerInputScope
import kotlin.math.abs

internal suspend fun PointerInputScope.detectBoardRotation(onRotate: (Int) -> Unit) {
    awaitEachGesture {
        val down = awaitFirstDown()
        val start = down.position
        val pointer = down.id
        val slop = viewConfiguration.touchSlop
        var moved = false
        var canceled = false
        var displacement = androidx.compose.ui.geometry.Offset.Zero
        down.consume()

        do {
            val event = awaitPointerEvent()
            if (event.changes.size != 1) canceled = true
            val change = event.changes.firstOrNull { it.id == pointer }
            if (change == null || change.isConsumed) canceled = true
            if (change != null) {
                displacement = change.position - start
                moved = moved || displacement.getDistance() > slop
            }
            event.changes.forEach { it.consume() }
            val pressed = event.changes.any { it.pressed }
        } while (pressed)

        if (!canceled) {
            if (!moved) {
                onRotate(if (start.x < size.width / 2f) -1 else 1)
            } else if (abs(displacement.x) > slop && abs(displacement.x) > abs(displacement.y)) {
                onRotate(if (displacement.x < 0f) -1 else 1)
            }
        }
    }
}
