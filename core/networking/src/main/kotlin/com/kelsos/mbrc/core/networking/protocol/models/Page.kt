package com.kelsos.mbrc.core.networking.protocol.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
class Page<T> {
  @Json(name = "total")
  var total: Int = MISSING_TOTAL

  @Json(name = "offset")
  var offset: Int = 0

  @Json(name = "limit")
  var limit: Int = 0

  @Json(name = "data")
  var data: List<T> = ArrayList()

  private companion object {
    const val MISSING_TOTAL = -1
  }
}
