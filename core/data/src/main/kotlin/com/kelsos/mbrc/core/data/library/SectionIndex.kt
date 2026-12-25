package com.kelsos.mbrc.core.data.library

import com.kelsos.mbrc.core.common.settings.SortOrder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class SectionCount(val initial: String, val size: Int)

class SectionIndex(counts: List<SectionCount>, order: SortOrder) {
  private val starts = mutableListOf<Int>()
  private val labels = mutableListOf<String>()

  init {
    var position = 0
    val ordered = if (order == SortOrder.DESC) counts.asReversed() else counts
    for (count in ordered) {
      require(count.size > 0)
      val label = sectionLabel(count.initial)
      if (labels.lastOrNull() != label) {
        starts.add(position)
        labels.add(label)
      }
      position += count.size
    }
  }

  fun labelAt(position: Int): String? {
    if (starts.isEmpty()) return null
    val match = starts.binarySearch(position.coerceAtLeast(0))
    return labels[if (match >= 0) match else -match - 2]
  }

  private fun sectionLabel(initial: String): String {
    if (initial.isEmpty()) return "#"
    val codePoint = initial.codePointAt(0)
    return if (Character.isLetter(codePoint)) {
      String(Character.toChars(Character.toUpperCase(codePoint)))
    } else {
      "#"
    }
  }
}

fun Flow<List<SectionCount>>.indexSections(order: SortOrder): Flow<SectionIndex> =
  map { SectionIndex(it, order) }

internal const val SECTION_COUNTS =
  "SELECT SUBSTR(sortKey, 1, 1) COLLATE NOCASE AS initial, COUNT(*) AS size FROM ("
internal const val SECTION_ORDER = ") GROUP BY initial ORDER BY initial COLLATE NOCASE"
internal const val ARTIST_KEY =
  "CASE WHEN LOWER(artist) LIKE 'the %' THEN SUBSTR(artist, 5) ELSE artist END"
private const val TRACK_ARTIST =
  "CASE WHEN TRIM(artist) = '' THEN album_artist ELSE artist END"

/** Orders tracks by the artist they display, see [com.kelsos.mbrc.core.data.library.track.Track]. */
internal const val TRACK_ARTIST_KEY =
  "CASE WHEN LOWER($TRACK_ARTIST) LIKE 'the %' THEN SUBSTR($TRACK_ARTIST, 5) " +
    "ELSE $TRACK_ARTIST END"
internal const val ALBUM_ARTIST_KEY =
  "CASE WHEN LOWER(album_artist) LIKE 'the %' THEN SUBSTR(album_artist, 5) ELSE album_artist END"
