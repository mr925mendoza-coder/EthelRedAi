package com.aztlan.antigravity.data.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import okhttp3.Dns
import okhttp3.OkHttpClient
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import javax.net.SocketFactory

/**
 * Two explicit network lanes:
 *
 *   DRONE lane    -> the drone's Wi-Fi (Tello / KY UFO sockets are bound by their own managers)
 *   INTERNET lane -> cellular, used by AI, map search, routing and map tiles
 *
 * Android treats a drone hotspot (no internet) as a poor network, so ordinary HTTP clients can end up
 * routed over it and fail. Here the internet clients are pointed at the cellular [Network] instead,
 * but ONLY when the current default network has no validated internet. On normal Wi-Fi with
 * internet (or no cellular at all) they use the default route, so no mobile data is wasted.
 *
 * The process is never bound to cellular (no bindProcessToNetwork), so drone sockets are unaffected.
 */
object NetworkLanes {

    private var cm: ConnectivityManager? = null
    @Volatile private var cellular: Network? = null
    private var registered = false

    fun init(context: Context) {
        if (registered) return
        val c = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        cm = c
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        try {
            // requestNetwork keeps the cellular radio up while Wi-Fi is also connected.
            c.requestNetwork(request, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { cellular = network }
                override fun onLost(network: Network) { if (cellular == network) cellular = null }
            })
            registered = true
        } catch (_: Exception) {
            // Missing permission or no cellular: internet clients just use the default route.
        }
    }

    /** The network internet traffic should use right now, or null for the system default. */
    fun internetNetwork(): Network? {
        val c = cm ?: return null
        val cell = cellular ?: return null
        val active = c.activeNetwork
        val caps = active?.let { c.getNetworkCapabilities(it) }
        val defaultHasInternet = caps != null &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        return if (defaultHasInternet) null else cell
    }

    /** Resolved per call so a lane change is picked up without rebuilding clients. */
    private object LaneSocketFactory : SocketFactory() {
        private fun f(): SocketFactory = internetNetwork()?.socketFactory ?: getDefault()
        override fun createSocket(): Socket = f().createSocket()
        override fun createSocket(host: String?, port: Int): Socket = f().createSocket(host, port)
        override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
            f().createSocket(host, port, localHost, localPort)
        override fun createSocket(host: InetAddress?, port: Int): Socket = f().createSocket(host, port)
        override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
            f().createSocket(address, port, localAddress, localPort)
    }

    private object LaneDns : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val n = internetNetwork() ?: return Dns.SYSTEM.lookup(hostname)
            return n.getAllByName(hostname).toList()
        }
    }

    /** Put an OkHttp client on the internet lane. */
    fun OkHttpClient.Builder.internetLane(): OkHttpClient.Builder =
        socketFactory(LaneSocketFactory).dns(LaneDns)

    fun newInternetClient(): OkHttpClient = OkHttpClient.Builder().internetLane().build()

    /** HttpURLConnection on the internet lane (map search / routing). */
    fun open(url: String): HttpURLConnection {
        val u = URL(url)
        val n = internetNetwork()
        return (if (n != null) n.openConnection(u) else u.openConnection()) as HttpURLConnection
    }
}
