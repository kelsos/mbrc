package com.kelsos.mbrc.feature.misc.whatsnew

sealed interface ChangelogEntry {
  data class Version(val release: String, val version: String) : ChangelogEntry

  data class Entry(val text: String, val type: EntryType) : ChangelogEntry
}

enum class EntryType {
  BUG,
  FEATURE,
  REMOVED
}
