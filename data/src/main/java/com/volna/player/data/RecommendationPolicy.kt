package com.volna.player.data

enum class CandidateSource {
    RELATED,
    ARTIST,
    ARTIST_TITLE,
    TITLE,
}

data class ScoredCandidate(
    val track: Track,
    val score: Double,
    val source: CandidateSource,
    val shared: Boolean,
)

object RecommendationPolicy {

    private const val TITLE_SHARE = 0.25
    private const val WINDOW = 10
    private const val MAX_PER_ARTIST = 2

    fun compose(
        candidates: List<ScoredCandidate>,
        existing: List<Track> = emptyList(),
        limit: Int = 20,
        medium: Boolean = true,
    ): List<Track> {
        if (candidates.isEmpty() || limit <= 0) return emptyList()

        val primary = candidates
            .filter { it.source != CandidateSource.TITLE }
            .sortedByDescending { it.score + sourceWeight(it.source) }
        val byTitle = candidates
            .filter { it.source == CandidateSource.TITLE }
            .sortedByDescending { it.score }

        val recentArtists = ArrayDeque<String>()
        val recentFamilies = ArrayDeque<String>()
        val recentFlags = ArrayDeque<Boolean>()
        val usedSigs = HashSet<String>()
        for (t in existing) {
            val sig = OnlineRepository.signature(t)
            if (sig.isNotBlank()) usedSigs.add(sig)
        }
        for (t in existing.takeLast(WINDOW)) {
            recentArtists.addLast(artistKey(t))
            recentFamilies.addLast(MusicFilter.titleFamily(t.title))
        }
        trim(recentArtists, WINDOW)
        trim(recentFamilies, WINDOW)

        val out = ArrayList<Track>(limit)
        val useMedium = medium && candidates.any { it.shared }

        fun add(candidate: ScoredCandidate, strictMedium: Boolean) {
            if (out.size >= limit) return
            val track = candidate.track
            val sig = OnlineRepository.signature(track)
            if (sig.isBlank() || sig in usedSigs) return
            val artist = artistKey(track)
            if (artist.isNotBlank() &&
                recentArtists.count { it == artist } >= MAX_PER_ARTIST
            ) {
                return
            }
            val family = MusicFilter.titleFamily(track.title)
            if (family.isNotBlank() && family in recentFamilies) return
            if (!candidate.shared && strictMedium && recentFlags.count { !it } >= 1) return
            out.add(track)
            usedSigs.add(sig)
            if (artist.isNotBlank()) recentArtists.addLast(artist)
            recentFamilies.addLast(family)
            recentFlags.addLast(candidate.shared)
            trim(recentArtists, WINDOW)
            trim(recentFamilies, WINDOW)
            trim(recentFlags, 3)
        }

        for (candidate in primary) add(candidate, useMedium)
        if (out.size < limit && useMedium) {
            for (candidate in primary) add(candidate, false)
        }

        val quota = if (primary.isEmpty()) {
            maxOf(1, (limit * TITLE_SHARE).toInt())
        } else {
            maxOf(1, (out.size * TITLE_SHARE).toInt())
        }
        var addedByTitle = 0
        for (candidate in byTitle) {
            if (addedByTitle >= quota || out.size >= limit) break
            val family = MusicFilter.titleFamily(candidate.track.title)
            if (family.isNotBlank() && family in recentFamilies) continue
            val before = out.size
            add(candidate, false)
            if (out.size > before) addedByTitle++
        }
        return out
    }

    private fun sourceWeight(source: CandidateSource): Double = when (source) {
        CandidateSource.RELATED -> 0.60
        CandidateSource.ARTIST -> 0.25
        CandidateSource.ARTIST_TITLE -> 0.20
        CandidateSource.TITLE -> 0.0
    }

    private fun artistKey(track: Track): String =
        MusicFilter.artistKey(track.artist).ifBlank { track.artist.lowercase() }

    private fun trim(queue: ArrayDeque<*>, size: Int) {
        while (queue.size > size) queue.removeFirst()
    }
}
