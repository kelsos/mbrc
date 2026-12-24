package com.kelsos.mbrc.core.common.settings

import kotlinx.coroutines.flow.Flow

enum class VolumeStep(val points: Int) {
  One(1),
  Two(2),
  Five(5),
  Ten(10);

  companion object {
    val Default = Five

    fun fromPoints(points: Int?): VolumeStep =
      entries.firstOrNull { it.points == points } ?: Default
  }
}

interface VolumeSettings {
  val volumeStepFlow: Flow<VolumeStep>
}
