package app.shizutalk.wireless

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

object AdbPorts {
    const val PAIRING = "_adb-tls-pairing._tcp"
    const val CONNECT = "_adb-tls-connect._tcp"

    private val direct = Executor { it.run() }

    fun watch(context: Context, type: String): Flow<Int> = callbackFlow {
        val nsd = context.getSystemService(NsdManager::class.java)
        val details = ConcurrentHashMap<String, NsdManager.ServiceInfoCallback>()
        val discovery = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(found: NsdServiceInfo) {
                val callback = object : NsdManager.ServiceInfoCallback {
                    override fun onServiceUpdated(service: NsdServiceInfo) {
                        if (service.port > 0 && isThisPhone(service.hostAddresses)) trySend(service.port)
                    }

                    override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit
                    override fun onServiceLost() = Unit
                    override fun onServiceInfoCallbackUnregistered() = Unit
                }
                if (details.putIfAbsent(found.serviceName, callback) == null) {
                    runCatching { nsd.registerServiceInfoCallback(found, direct, callback) }
                }
            }

            override fun onServiceLost(lost: NsdServiceInfo) {
                details.remove(lost.serviceName)?.let { runCatching { nsd.unregisterServiceInfoCallback(it) } }
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                close()
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
        }
        try {
            nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, discovery)
        } catch (e: RuntimeException) {
            close()
        }
        awaitClose {
            details.values.forEach { runCatching { nsd.unregisterServiceInfoCallback(it) } }
            runCatching { nsd.stopServiceDiscovery(discovery) }
        }
    }

    internal fun isThisPhone(found: List<InetAddress>, own: List<InetAddress> = ownAddresses()): Boolean =
        found.any { address -> own.any { it.address.contentEquals(address.address) } }

    private fun ownAddresses(): List<InetAddress> = runCatching {
        NetworkInterface.getNetworkInterfaces().asSequence().filter { it.isUp }.flatMap { it.inetAddresses.asSequence() }.toList()
    }.getOrDefault(emptyList())
}
