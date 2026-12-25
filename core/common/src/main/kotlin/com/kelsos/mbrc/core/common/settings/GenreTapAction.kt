package com.kelsos.mbrc.core.common.settings

/** What tapping a genre in the library opens. */
enum class GenreTapAction(val value: String) {
  ARTISTS("artists"),
  ALBUMS("albums"),
  TRACKS("tracks");

  companion object {
    fun fromString(value: String): GenreTapAction = entries.find { it.value == value } ?: ARTISTS
  }
}
