package com.kelsos.mbrc.core.networking.discovery

import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import java.net.Inet4Address
import java.net.InetAddress
import org.junit.Test

class MdnsBrowserTest {
  private val local = InetAddress.getByName("192.168.1.10") as Inet4Address
  private val peer = InetAddress.getByName("192.168.1.130") as Inet4Address

  @Test
  fun `subnet comparison supports non byte prefixes and rejects invalid lengths`() {
    assertThat(Subnet(local, -1).contains(peer)).isFalse()
    assertThat(Subnet(local, 0).contains(peer)).isTrue()
    assertThat(Subnet(local, 24).contains(peer)).isTrue()
    assertThat(Subnet(local, 25).contains(peer)).isFalse()
    assertThat(Subnet(local, 32).contains(local)).isTrue()
    assertThat(Subnet(local, 32).contains(peer)).isFalse()
    assertThat(Subnet(local, 33).contains(local)).isFalse()
  }

  @Test
  fun `v4 only and multi protocol plugins use the same ordered IPv4 candidates`() {
    val addresses = listOf(
      InetAddress.getByName("172.20.80.1"),
      InetAddress.getByName("::1"),
      peer,
      peer
    )
    for (versions in listOf("4", "4,5", "4,5,6")) {
      val txt = mapOf("name" to "Desktop".encodeToByteArray(), "protocol" to versions.toByteArray())
      val messages = mdnsMessages("PC", txt, addresses, 3001, Subnet(local, 24))
      assertThat(messages).containsExactly(
        DiscoveryMessage("Desktop", "192.168.1.130", 3001),
        DiscoveryMessage("Desktop", "172.20.80.1", 3001)
      ).inOrder()
    }
  }

  @Test
  fun `missing TXT uses the service instance`() {
    val messages = mdnsMessages("PC", emptyMap(), listOf(peer), 3000, null)
    assertThat(messages.single().name).isEqualTo("PC")
  }
}

@Suppress("DEPRECATION")
class LegacyMdnsBrowserTest {
  @Test
  fun `legacy resolution waits for the previous callback even on failure`() {
    val manager = mockk<NsdManager>(relaxed = true)
    val discovery = slot<NsdManager.DiscoveryListener>()
    val resolver = slot<NsdManager.ResolveListener>()
    val scan = checkNotNull(AndroidMdnsBrowser(manager) { null }.start())
    verify { manager.discoverServices("_mbrc._tcp", any(), capture(discovery)) }
    val first = mockk<NsdServiceInfo> { every { serviceName } returns "First" }
    val second = mockk<NsdServiceInfo> { every { serviceName } returns "Second" }
    discovery.captured.onServiceFound(first)
    discovery.captured.onServiceFound(second)
    verify { manager.resolveService(first, capture(resolver)) }
    verify(exactly = 0) { manager.resolveService(second, any()) }
    resolver.captured.onResolveFailed(first, 0)
    verify { manager.resolveService(second, any()) }
    scan.close()
  }
}
