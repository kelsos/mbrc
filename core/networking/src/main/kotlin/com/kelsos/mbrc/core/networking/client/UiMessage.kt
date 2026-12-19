package com.kelsos.mbrc.core.networking.client

import kotlinx.coroutines.flow.MutableSharedFlow

interface UiMessageQueue {
  val messages: MutableSharedFlow<UiMessage>
}

class UiMessageQueueImpl : UiMessageQueue {
  override val messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = EXTRA_BUFFER_CAPACITY)

  companion object {
    private const val EXTRA_BUFFER_CAPACITY = 20
  }
}

sealed interface UiMessage {
  object NotAllowed : UiMessage

  object PartyModeCommandUnavailable : UiMessage

  class PluginUpdateRequired(val pluginVersion: String, val minimumVersion: String) : UiMessage

  object PluginUpdateAvailable : UiMessage

  /** A host from a connect link was saved as the default and the app is connecting to it. */
  class ConnectingTo(val name: String) : UiMessage

  // Connection Error Messages
  sealed interface ConnectionError : UiMessage {
    object ServerNotFound : ConnectionError

    object ConnectionTimeout : ConnectionError

    object ConnectionRefused : ConnectionError

    object NetworkUnavailable : ConnectionError

    object AuthenticationFailed : ConnectionError

    object UnsupportedProtocolVersion : ConnectionError

    data class UnknownConnectionError(val message: String) : ConnectionError

    object AllRetriesExhausted : ConnectionError
  }
}
