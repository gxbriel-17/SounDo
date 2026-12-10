package com.gxbriel.soundo.playback

/** Queue entries are occurrences; equal track IDs do not make two positions interchangeable. */
internal fun <T> removeQueueOccurrenceAt(items: List<T>, index: Int): List<T>? {
    if (index !in items.indices) return null
    return items.toMutableList().apply { removeAt(index) }
}

/** Moves the exact occurrence selected by the queue UI, including when IDs are duplicated. */
internal fun <T> moveQueueOccurrence(items: List<T>, fromIndex: Int, toIndex: Int): List<T>? {
    if (fromIndex !in items.indices || toIndex !in items.indices) return null
    if (fromIndex == toIndex) return items
    val mutable = items.toMutableList()
    mutable.add(toIndex, mutable.removeAt(fromIndex))
    return mutable
}

/** Returns the saved cursor only when both queue views still refer to the same occurrence at that index. */
internal fun <T> alignedQueueOccurrenceIndex(
    activeQueue: List<T>,
    savedQueue: List<T>,
    index: Int,
    idOf: (T) -> String,
): Int? {
    if (index !in activeQueue.indices || index !in savedQueue.indices) return null
    return index.takeIf { idOf(activeQueue[index]) == idOf(savedQueue[index]) }
}
