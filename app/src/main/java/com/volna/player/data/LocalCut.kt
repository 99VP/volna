package com.volna.player.data

/** Пары флажков: участки между 1-2, 3-4 и т.д. будут вырезаны. */
internal fun removedIntervals(flagsMs: List<Long>): List<Pair<Long, Long>> =
    flagsMs.sorted()
        .chunked(2)
        .filter { it.size == 2 && it[1] > it[0] }
        .map { it[0] to it[1] }

/** Оставшиеся куски трека после вырезания отмеченных участков. */
internal fun keptSegments(
    startMs: Long,
    endMs: Long,
    flagsMs: List<Long>,
): List<Pair<Long, Long>> {
    if (endMs <= startMs) return emptyList()
    val out = ArrayList<Pair<Long, Long>>()
    var cursor = startMs
    for ((from, to) in removedIntervals(flagsMs)) {
        val a = from.coerceIn(startMs, endMs)
        val b = to.coerceIn(startMs, endMs)
        if (b <= a) continue
        if (a > cursor) out.add(cursor to a)
        cursor = maxOf(cursor, b)
    }
    if (cursor < endMs) out.add(cursor to endMs)
    return out
}

/** Следующая точка, которую можно слушать: перескакивает вырезанные участки. */
internal fun audiblePosition(
    positionMs: Long,
    startMs: Long,
    endMs: Long,
    flagsMs: List<Long>,
): Long {
    if (positionMs < startMs || positionMs >= endMs) return startMs
    val hit = removedIntervals(flagsMs).firstOrNull {
        positionMs >= it.first && positionMs < it.second
    }
    return hit?.second ?: positionMs
}
