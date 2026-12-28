package app.shizutalk.wireless

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.security.MessageDigest

object HomeNetwork {
    private const val LENGTH = 16

    fun current(context: Context): String? {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        val wifi = manager.allNetworks.firstOrNull {
            manager.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        } ?: return null
        return manager.getLinkProperties(wifi)?.let(::of)
    }

    private fun of(link: LinkProperties): String = mark(
        gateways = link.routes.filter { it.isDefaultRoute }.mapNotNull { it.gateway as? Inet4Address }.mapNotNull { it.hostAddress },
        dhcp = link.dhcpServerAddress?.hostAddress,
        domains = link.domains,
    )

    internal fun mark(gateways: List<String>, dhcp: String?, domains: String?): String {
        val text = listOf(gateways.distinct().sorted().joinToString(","), dhcp.orEmpty(), domains.orEmpty()).joinToString("|")
        return MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }.take(LENGTH)
    }
}
