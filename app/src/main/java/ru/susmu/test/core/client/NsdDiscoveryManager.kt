package ru.susmu.test.core.client

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import ru.susmu.test.core.server.LocalTestServer

/**
 * Найденный в локальной Wi-Fi сети сервер преподавателя.
 */
data class DiscoveredServer(
    val serviceName: String,
    val host: String,
    val port: Int
)

/**
 * Обёртка над Android NsdManager для автоматического поиска сервера тестирования в LAN.
 */
class NsdDiscoveryManager(
    context: Context
) {

    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager

    @Suppress("DEPRECATION")
    fun discoverServers(): Flow<List<DiscoveredServer>> = callbackFlow {
        val discovered = linkedMapOf<String, DiscoveredServer>()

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

        nsdManager.discoverServices(
            LocalTestServer.SERVICE_TYPE,
            NsdManager.PROTOCOL_DNS_SD,
            discoveryListener
        )

        awaitClose {
            runCatching { nsdManager.stopServiceDiscovery(discoveryListener) }
        }
    }
}
