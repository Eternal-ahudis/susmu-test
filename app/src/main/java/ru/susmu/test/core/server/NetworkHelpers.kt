package ru.susmu.test.core.server

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Поиск локального IPv4-адреса устройства в Wi-Fi или Hotspot-подсети.
 */
object LocalNetworkInfo {

    fun findLocalIpv4Address(): String? {
        val candidates = mutableListOf<Pair<Int, String>>()
        val interfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull() ?: return null

        while (interfaces.hasMoreElements()) {
            val iface = interfaces.nextElement()
            if (!iface.isUp || iface.isLoopback) continue

            val name = iface.name.lowercase()
            val priority = when {
                name.startsWith("wlan") -> 1
                name.startsWith("ap") || name.startsWith("swlan") || name.startsWith("softap") -> 2
                name.startsWith("eth") -> 3
                else -> 4
            }

            val addresses = iface.inetAddresses
            while (addresses.hasMoreElements()) {
                val addr = addresses.nextElement()
                if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                    candidates += priority to addr.hostAddress.orEmpty()
                }
            }
        }

        return candidates
            .filter { it.second.isNotBlank() }
            .minByOrNull { it.first }
            ?.second
    }
}

/**
 * Регистрирует локальный сервер тестирования в сети через Android NsdManager (`_susmutest._tcp.`).
 */
class NsdServiceRegistrar(
    context: Context
) {
    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private var activeListener: NsdManager.RegistrationListener? = null

    @Synchronized
    fun register(serviceName: String, port: Int) {
        unregister()

        val serviceInfo = NsdServiceInfo().apply {
            this.serviceName = serviceName
            this.serviceType = LocalTestServer.SERVICE_TYPE
            this.port = port
        }

        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
        }
        activeListener = listener
        runCatching {
            nsdManager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    @Synchronized
    fun unregister() {
        val listener = activeListener ?: return
        activeListener = null
        runCatching {
            nsdManager.unregisterService(listener)
        }
    }
}
