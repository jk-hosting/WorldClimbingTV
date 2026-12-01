package com.jk.worldclimbingtv.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.node.ModifierNodeElement

/**
 * Counts how many nodes carrying a given FocusRequester are attached right now.
 *
 * A `focusProperties { enter = { requester } }` lambda must never return a FocusRequester whose
 * node is gone: Compose then throws "FocusRequester is not initialized" from inside a frame (no
 * way to catch it). Layout info lags behind (an item removed this frame, e.g. a card leaving
 * Continue watching after "Mark as watched", can still look visible), so attachment is tracked
 * with the node lifecycle itself, which updates in the same step as the requester's own node.
 */
class AttachCount {
    internal var count = 0
    val attached: Boolean get() = count > 0
}

/** Put next to the `focusRequester(...)` it guards, on the same element. */
fun Modifier.trackAttach(counter: AttachCount): Modifier = this then AttachTrackerElement(counter)

private class AttachTrackerElement(val counter: AttachCount) : ModifierNodeElement<AttachTrackerNode>() {
    override fun create() = AttachTrackerNode(counter)

    override fun update(node: AttachTrackerNode) {
        if (node.counter !== counter) {
            if (node.isAttached) {
                node.counter.count--
                counter.count++
            }
            node.counter = counter
        }
    }

    override fun equals(other: Any?) = other is AttachTrackerElement && other.counter === counter
    override fun hashCode() = System.identityHashCode(counter)
}

private class AttachTrackerNode(var counter: AttachCount) : Modifier.Node() {
    override fun onAttach() {
        counter.count++
    }

    override fun onDetach() {
        counter.count--
    }
}
