package com.kelsos.mbrc.core.networking.discovery

import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import java.net.InetAddress
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AndroidMdnsBrowserTest {
  private val manager = mockk<NsdManager>(relaxed = true)
  private val browser = AndroidMdnsBrowser(manager) { null }

  @Test
  fun `updates replace addresses and lost services disappear before closing the scan`() {
    val discovery = slot<NsdManager.DiscoveryListener>()
    val callback = slot<NsdManager.ServiceInfoCallback>()
    val scan = checkNotNull(browser.start())
    verify {
      manager.discoverServices("_mbrc._tcp", NsdManager.PROTOCOL_DNS_SD, capture(discovery))
    }
    val service = NsdServiceInfo().apply {
      serviceName = "Desktop"
      port = 3000
      hostAddresses = listOf(InetAddress.getByName("192.168.1.55"))
    }
    discovery.captured.onServiceFound(service)
    verify { manager.registerServiceInfoCallback(service, any(), capture(callback)) }
    callback.captured.onServiceUpdated(service)
    assertThat(scan.results().single().address).isEqualTo("192.168.1.55")
    service.hostAddresses = listOf(InetAddress.getByName("192.168.1.56"))
    callback.captured.onServiceUpdated(service)
    assertThat(scan.results().single().address).isEqualTo("192.168.1.56")
    discovery.captured.onServiceLost(service)
    assertThat(scan.results()).isEmpty()
    scan.close()
    verify(exactly = 1) { manager.unregisterServiceInfoCallback(callback.captured) }
    verify(exactly = 1) { manager.stopServiceDiscovery(discovery.captured) }
  }

  @Test
  fun `late callbacks cannot replace or remove a rediscovered service`() {
    val discovery = slot<NsdManager.DiscoveryListener>()
    val callbacks = mutableListOf<NsdManager.ServiceInfoCallback>()
    every {
      manager.registerServiceInfoCallback(any<NsdServiceInfo>(), any(), capture(callbacks))
    } returns Unit
    val scan = checkNotNull(browser.start())
    verify { manager.discoverServices("_mbrc._tcp", any(), capture(discovery)) }
    val service = NsdServiceInfo().apply {
      serviceName = "Desktop"
      port = 3000
      hostAddresses = listOf(InetAddress.getByName("192.168.1.55"))
    }
    discovery.captured.onServiceFound(service)
    discovery.captured.onServiceLost(service)
    discovery.captured.onServiceFound(service)
    callbacks.last().onServiceUpdated(service)
    service.port = 4000
    callbacks.first().onServiceUpdated(service)
    callbacks.first().onServiceLost()
    assertThat(scan.results().single().port).isEqualTo(3000)
    scan.close()
    verify(exactly = 1) { manager.unregisterServiceInfoCallback(callbacks.last()) }
  }

  @Test
  fun `a rejected browse leaves the UDP path available`() {
    every {
      manager.discoverServices(any<String>(), any(), any())
    } throws SecurityException("restricted")
    assertThat(browser.start()).isNull()
  }
}
