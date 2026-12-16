package com.kelsos.mbrc.core.networking

import com.kelsos.mbrc.core.networking.protocol.base.Protocol
import java.io.IOException

/**
 * The plugin answered [request] with a payload the app cannot read, such as a string where an
 * object is expected. It is an [IOException] so every caller that already handles a failed
 * request handles this one too.
 */
class MalformedReplyException(request: Protocol, cause: Throwable) :
  IOException("The plugin sent an unreadable reply to ${request.context}", cause)
