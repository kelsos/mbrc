package com.kelsos.mbrc.core.networking.discovery

import com.kelsos.mbrc.core.networking.connectlink.ConnectLinkParser
import com.kelsos.mbrc.core.networking.connectlink.PluginProbe
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal data class Announcement(val message: DiscoveryMessage, val sender: String)

private data class Endpoint(val address: String, val port: Int)

private const val MAX_PORT = 65535
private const val MAX_PARALLEL_PROBES = 4
internal const val PROBE_ROUND_MS = 3000L

internal suspend fun verifyAnnouncements(
  announcements: List<Announcement>,
  probe: PluginProbe
): DiscoveryStop {
  if (announcements.isEmpty()) return DiscoveryStop.NotFound

  val attempted = mutableSetOf<Endpoint>()
  val reachable = ConcurrentHashMap.newKeySet<Endpoint>()

  suspend fun verify(endpoints: List<Endpoint>) {
    val batches = endpoints
      .filter { attempted.add(it) && ConnectLinkParser.isLocalAddress(it.address) }
      .chunked(MAX_PARALLEL_PROBES)
    for (batch in batches) {
      withTimeoutOrNull(PROBE_ROUND_MS / batches.size) {
        for (endpoint in batch) {
          launch {
            if (probe.answers(endpoint.address, endpoint.port)) reachable.add(endpoint)
          }
        }
      }
    }
  }

  val candidates = announcements.filter { it.message.port in 1..MAX_PORT }
  fun Announcement.advertised() = Endpoint(message.address, message.port)
  fun Announcement.source() = Endpoint(sender, message.port)

  verify(candidates.map { it.advertised() })
  verify(candidates.filterNot { it.advertised() in reachable }.map { it.source() })

  val settings = candidates.mapNotNull { reply ->
    val endpoint = listOf(reply.advertised(), reply.source()).firstOrNull { it in reachable }
    endpoint?.let { reply.message.copy(address = it.address).toConnection() }
  }.distinctBy { it.address to it.port }
  return if (settings.isEmpty()) DiscoveryStop.Unreachable else DiscoveryStop.Complete(settings)
}
