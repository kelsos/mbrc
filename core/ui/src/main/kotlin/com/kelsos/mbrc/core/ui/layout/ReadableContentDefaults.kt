package com.kelsos.mbrc.core.ui.layout

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object ReadableContentDefaults {
  /**
   * Beyond roughly this width a settings row or a paragraph stops being easier to read and starts
   * being a line the eye has to track back across, with the control it belongs to a screen away
   * from its label.
   */
  val MaxWidth: Dp = 720.dp
}
