package com.saif.downloader

// Move only within the current browsing mode. The other group's slots stay untouched.
internal fun <T> moveInGroup(
    tabs: List<T>, from: T, to: T, included: (T) -> Boolean,
): List<T>? {
    val group = tabs.filter(included).toMutableList()
    val start = group.indexOf(from)
    val end = group.indexOf(to)
    if (start < 0 || end < 0 || start == end) return null
    group.add(end, group.removeAt(start))
    val next = group.iterator()
    return tabs.map { if (included(it)) next.next() else it }
}

// Keep the active session first on disk for older versions and eager loading.
// Old snapshots already have sequential index|timestamp entries.
internal fun restoredSlots(times: List<String>, count: Int): List<Int> {
    val slots = times.take(count).mapNotNull { it.substringBefore('|').toIntOrNull() }
    val original = (0 until count).toList()
    return if (slots.sorted() == original) slots else original
}
