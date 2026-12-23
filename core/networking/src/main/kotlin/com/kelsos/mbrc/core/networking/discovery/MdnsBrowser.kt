package com.kelsos.mbrc.core.networking.discovery

import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import androidx.annotation.RequiresApi
import java.io.Closeable
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.Executor
import timber.log.Timber

fun interface MdnsBrowser {
  fun start(): MdnsScan?
}

interface MdnsScan : Closeable {
  fun results(): List<DiscoveryMessage>
}

internal data class Subnet(val address: Inet4Address, val prefixLength: Int) {
  fun contains(candidate: Inet4Address): Boolean {
    if (prefixLength !in 0..Int.SIZE_BITS) return false
    val local = address.address
    val remote = candidate.address
    return (0 until prefixLength).all { bit ->
      val index = bit / Byte.SIZE_BITS
      val offset = bit % Byte.SIZE_BITS
      val mask = 0x80 ushr offset
      val difference = local[index].toInt() xor remote[index].toInt()
      difference and mask == 0
    }
  }
}

internal fun mdnsMessages(
  instance: String,
  attributes: Map<String, ByteArray?>,
  addresses: List<InetAddress>,
  port: Int,
  subnet: Subnet?
): List<DiscoveryMessage> {
  val name = attributes["name"]?.decodeToString()?.takeIf { it.isNotBlank() } ?: instance
  return addresses.filterIsInstance<Inet4Address>()
    .distinct()
    .sortedByDescending { subnet?.contains(it) == true }
    .map { DiscoveryMessage(name, it.hostAddress.orEmpty(), port) }
}

internal class AndroidMdnsBrowser(
  private val manager: NsdManager?,
  private val subnet: () -> Subnet?
) : MdnsBrowser {
  override fun start(): MdnsScan? = manager?.let {
    nsdCall { BrowseSession(it, subnet()).start() }
  }
}

private const val MAX_RESULTS = RemoteServiceDiscoveryImpl.MAX_ANNOUNCEMENTS
private const val SERVICE_TYPE = "_mbrc._tcp"

private class Registration(val service: NsdServiceInfo) {
  var messages: List<DiscoveryMessage> = emptyList()
  var subscription: Closeable? = null
}

private class BrowseSession(private val manager: NsdManager, private val subnet: Subnet?) :
  MdnsScan,
  NsdManager.DiscoveryListener {
  private val services = linkedMapOf<String, Registration>()
  private val pending = ArrayDeque<Registration>()
  private var resolving = false
  private var closed = false

  fun start() = apply {
    manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, this)
  }

  @Synchronized
  override fun results() = services.values.asSequence()
    .flatMap { it.messages }
    .distinctBy { it.address to it.port }
    .take(MAX_RESULTS)
    .toList()

  @Synchronized
  override fun onServiceFound(service: NsdServiceInfo) {
    val key = service.serviceName
    if (closed || key in services || services.size >= MAX_RESULTS) {
      return
    }
    val entry = Registration(service)
    services[key] = entry
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      entry.subscription = nsdCall { subscribe(entry) }
      if (entry.subscription == null) remove(entry)
    } else {
      pending.addLast(entry)
      resolveNext()
    }
  }

  @Synchronized
  override fun onServiceLost(service: NsdServiceInfo) {
    services[service.serviceName]?.let { remove(it) }
  }

  @Synchronized
  fun remove(entry: Registration) {
    if (services.remove(entry.service.serviceName, entry)) {
      pending.remove(entry)
      entry.subscription?.close()
    }
  }

  @Synchronized
  fun update(entry: Registration, info: NsdServiceInfo, addresses: List<InetAddress>) {
    val key = entry.service.serviceName
    if (!closed && services[key] === entry) {
      entry.messages = mdnsMessages(key, info.attributes, addresses, info.port, subnet)
    }
  }

  @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
  private fun subscribe(entry: Registration): Closeable {
    val callback = object : NsdManager.ServiceInfoCallback {
      override fun onServiceUpdated(info: NsdServiceInfo) = update(entry, info, info.hostAddresses)

      override fun onServiceLost() = remove(entry)

      override fun onServiceInfoCallbackRegistrationFailed(code: Int) = remove(entry)

      override fun onServiceInfoCallbackUnregistered() = Unit
    }
    manager.registerServiceInfoCallback(entry.service, Executor { it.run() }, callback)
    return Closeable { nsdCall { manager.unregisterServiceInfoCallback(callback) } }
  }

  @Suppress("DEPRECATION")
  private fun resolveNext() {
    while (!closed && !resolving && pending.isNotEmpty()) {
      val entry = pending.removeFirst()
      resolving = true
      val listener = object : NsdManager.ResolveListener {
        override fun onServiceResolved(info: NsdServiceInfo) {
          update(entry, info, listOfNotNull(info.host))
          resolved()
        }

        override fun onResolveFailed(info: NsdServiceInfo, code: Int) {
          remove(entry)
          resolved()
        }
      }
      if (nsdCall { manager.resolveService(entry.service, listener) } == null) {
        remove(entry)
        resolving = false
      }
    }
  }

  @Synchronized
  fun resolved() {
    resolving = false
    resolveNext()
  }

  override fun onDiscoveryStarted(type: String) = Unit

  override fun onDiscoveryStopped(type: String) = Unit

  override fun onStartDiscoveryFailed(type: String, code: Int) = Unit

  override fun onStopDiscoveryFailed(type: String, code: Int) = Unit

  @Synchronized
  override fun close() {
    closed = true
    nsdCall { manager.stopServiceDiscovery(this) }
    val subscriptions = services.values.mapNotNull { it.subscription }
    services.clear()
    subscriptions.forEach { it.close() }
    pending.clear()
  }
}

@Suppress("TooGenericExceptionCaught")
internal fun <T> nsdCall(block: () -> T): T? = try {
  block()
} catch (error: RuntimeException) {
  Timber.w(error, "Android service discovery unavailable")
  null
}
