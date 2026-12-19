package com.kelsos.mbrc.feature.minicontrol

sealed interface MiniControlAction {
  data object PlayPrevious : MiniControlAction

  data object PlayNext : MiniControlAction

  data object PlayPause : MiniControlAction

  data object Stop : MiniControlAction
}
