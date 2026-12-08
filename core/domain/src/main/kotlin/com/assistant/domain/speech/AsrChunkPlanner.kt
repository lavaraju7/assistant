package com.assistant.domain.speech

/** A span of the recording sent to the speech recogniser in one call. */
data class AsrChunk(val startMs: Long, val endMs: Long) {
    val durationMs: Long get() = endMs - startMs
}

/**
 * Splits a recording into recogniser calls (P2.1 Task 2, decision 38, ARCHITECTURE.md section 8).
 *
 * Whisper's encoder covers 30 s of audio, so a longer recording sent in one call loses words. The
 * planner groups VAD speech segments, in order, into chunks no longer than [maxChunkMs], splits a
 * single longer segment, and pads each chunk by [padMs] so word edges are not clipped. Silence
 * between chunks is skipped. With no speech segments at all (VAD found nothing) the whole
 * recording is covered in fixed windows, so nothing is lost.
 *
 * Guarantees: chunks are in order, never overlap, lie within [0, totalMs], each is at most
 * [maxChunkMs] long, and every speech millisecond is inside exactly one chunk.
 */
object AsrChunkPlanner {

    const val DEFAULT_MAX_CHUNK_MS = 28_000L
    const val DEFAULT_PAD_MS = 200L

    fun plan(
        segments: List<SpeechSegment>,
        totalMs: Long,
        maxChunkMs: Long = DEFAULT_MAX_CHUNK_MS,
        padMs: Long = DEFAULT_PAD_MS
    ): List<AsrChunk> {
        require(maxChunkMs > 2 * padMs) { "maxChunkMs must exceed twice padMs" }
        if (totalMs <= 0) return emptyList()

        val speech = segments
            .filter { it.isSpeech && it.endMs > it.startMs }
            .map { it.startMs.coerceIn(0, totalMs) to it.endMs.coerceIn(0, totalMs) }
            .filter { (s, e) -> e > s }
            .sortedBy { it.first }
        if (speech.isEmpty()) return fixedWindows(0, totalMs, maxChunkMs)

        // Speech pieces no longer than the room left after padding.
        val room = maxChunkMs - 2 * padMs
        val pieces = speech.flatMap { (s, e) -> fixedWindows(s, e, room).map { it.startMs to it.endMs } }

        // Group consecutive pieces while the group still fits.
        val groups = mutableListOf<Pair<Long, Long>>()
        for ((s, e) in pieces) {
            val last = groups.lastOrNull()
            if (last != null && e - last.first <= room) {
                groups[groups.lastIndex] = last.first to maxOf(last.second, e)
            } else {
                groups.add(s to e)
            }
        }

        // Pad without overlapping neighbours or leaving the recording.
        return groups.mapIndexed { i, (s, e) ->
            val prevEnd = if (i > 0) groups[i - 1].second else 0L
            val nextStart = if (i < groups.lastIndex) groups[i + 1].first else totalMs
            val start = maxOf(s - padMs, (prevEnd + s) / 2, 0L)
            val end = minOf(e + padMs, (e + nextStart + 1) / 2, totalMs)
            AsrChunk(start, end)
        }
    }

    private fun fixedWindows(from: Long, to: Long, size: Long): List<AsrChunk> {
        val out = mutableListOf<AsrChunk>()
        var s = from
        while (s < to) {
            val e = minOf(s + size, to)
            out.add(AsrChunk(s, e))
            s = e
        }
        return out
    }
}
