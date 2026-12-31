package com.jeiel85.tailkeeper.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.jeiel85.tailkeeper.core.Tailnet
import com.jeiel85.tailkeeper.core.Tunnel
import java.util.concurrent.ConcurrentHashMap

/** 폰의 망 상태를 시스템이 알려 주는 대로 받아 둔다. */
class NetWatch(context: Context, private val onChange: (newNetwork: Boolean) -> Unit) {
  data class View(val tunnel: Tunnel, val online: Boolean, val peers: List<String>)

  private val manager = context.getSystemService(ConnectivityManager::class.java)
  private val tunnels = ConcurrentHashMap<Network, LinkProperties>()
  private val outside = ConcurrentHashMap.newKeySet<Network>()

  private val tunnelCallback = object : ConnectivityManager.NetworkCallback() {
    override fun onLinkPropertiesChanged(network: Network, properties: LinkProperties) {
      val before = tunnels.put(network, properties)
      if (before == null || isTailscale(before) != isTailscale(properties)) onChange(false)
    }

    override fun onLost(network: Network) {
      tunnels.remove(network)
      onChange(false)
    }
  }

  private val outsideCallback = object : ConnectivityManager.NetworkCallback() {
    override fun onAvailable(network: Network) {
      if (outside.add(network)) onChange(true)
    }

    override fun onLost(network: Network) {
      outside.remove(network)
      onChange(false)
    }
  }

  fun start() {
    manager.registerNetworkCallback(
      NetworkRequest.Builder()
        .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
        .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        // Tailscale의 앱별 제외 목록에 이 앱이 들어 있어도 터널을 볼 수 있게 한다.
        .setIncludeOtherUidNetworks(true)
        .build(),
      tunnelCallback,
    )
    manager.registerNetworkCallback(
      NetworkRequest.Builder()
        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        .addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        .build(),
      outsideCallback,
    )
  }

  fun stop() {
    manager.unregisterNetworkCallback(tunnelCallback)
    manager.unregisterNetworkCallback(outsideCallback)
  }

  fun look(): View {
    val seen = tunnels.values.toList()
    val ours = seen.firstOrNull(::isTailscale)
    return View(
      tunnel = when {
        ours != null -> Tunnel.UP
        seen.isNotEmpty() -> Tunnel.OTHER_VPN
        else -> Tunnel.OFF
      },
      online = outside.isNotEmpty(),
      peers = ours?.let { p ->
        Tailnet.peers(
          hostRoutes = p.routes.filter { it.destination.prefixLength == 32 }.map { it.destination.address },
          own = p.linkAddresses.map { it.address },
        )
      }.orEmpty(),
    )
  }

  private fun isTailscale(p: LinkProperties) = p.linkAddresses.any { Tailnet.owns(it.address) }
}
