package ru.susmu.test.core.client

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import ru.susmu.test.core.server.LocalTestServer
import java.util.concurrent.ConcurrentHashMap

/**
 * Найденный в локальной Wi-Fi сети сервер преподавателя.
 */
data class DiscoveredServer(
    val serviceName: String,
    val host: String,
    val port: Int
) {
    val baseUrl: String
        get() = "http://$host:$port"
}

/**
 * Поиск локальных сессий `_susmutest._tcp.` через Android NsdManager.
 */
class NsdDiscoveryManager(
    context: Context
) {

    private val appContext = context.applicationContext
    private val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as NsdManager

    @Suppress("DEPRECATION")
    fun discoverServers(): Flow<List<DiscoveredServer>> = callbackFlow {
        val discovered = ConcurrentHashMap<String, DiscoveredServer>()
        val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val multicastLock = runCatching {
            wifiManager?.createMulticastLock("SusmuNsdDiscoveryLock")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()

        val discoveryListener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) = Unit

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                nsdManager.resolveService(
                    serviceInfo,
                    object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit

                        override fun onServiceResolved(resolved: NsdServiceInfo) {
                            val host = resolved.host?.hostAddress ?: return
                            val item = DiscoveredServer(
                                serviceName = resolved.serviceName,
                                host = host,
                                port = resolved.port
                            )
                            discovered[item.serviceName] = item
                            trySend(discovered.values.toList())
                        }
                    }
                )
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                discovered.remove(serviceInfo.serviceName)
                trySend(discovered.values.toList())
            }

            override fun onDiscoveryStopped(serviceType: String) = Unit

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                close()
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }

        runCatching {
            nsdManager.discoverServices(
                LocalTestServer.SERVICE_TYPE,
                NsdManager.PROTOCOL_DNS_SD,
                discoveryListener
            )
        }.onFailure {
            close(it)
        }

        awaitClose {
            runCatching { nsdManager.stopServiceDiscovery(discoveryListener) }
            runCatching {
                if (multicastLock?.isHeld == true) multicastLock.release()
            }
        }
    }
}
