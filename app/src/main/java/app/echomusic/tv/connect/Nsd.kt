package app.echomusic.tv.connect

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import app.echomusic.tv.data.Peer
import java.net.Inet4Address
import java.net.NetworkInterface

fun localIpv4(): String? {
    return try {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress }
            ?.hostAddress
    } catch (e: Exception) {
        null
    }
}

/** Anuncia y descubre `_echomusic._tcp.` (mismo servicio mDNS que usa el Desktop). */
class Nsd(
    ctx: Context,
    private val selfId: String,
    private val selfName: String,
    private val onPeers: (List<Peer>) -> Unit,
) {
    companion object { const val TYPE = "_echomusic._tcp." }

    private val app = ctx.applicationContext
    private val nsd = app.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifi = app.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private var lock: WifiManager.MulticastLock? = null
    private var regListener: NsdManager.RegistrationListener? = null
    private var discListener: NsdManager.DiscoveryListener? = null
    private val peers = LinkedHashMap<String, Peer>() // serviceName -> peer
    private val queue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private val mySvcName = "echomusic-$selfId"

    @Synchronized
    fun start(port: Int) {
        try {
            lock = wifi.createMulticastLock("echo-connect").apply { setReferenceCounted(false); acquire() }
        } catch (_: Exception) {}
        register(port)
        discover()
    }

    @Synchronized
    fun stop() {
        try { regListener?.let { nsd.unregisterService(it) } } catch (_: Exception) {}
        try { discListener?.let { nsd.stopServiceDiscovery(it) } } catch (_: Exception) {}
        try { lock?.release() } catch (_: Exception) {}
        regListener = null; discListener = null; lock = null
    }

    private fun register(port: Int) {
        val info = NsdServiceInfo().apply {
            serviceName = mySvcName
            serviceType = TYPE
            this.port = port
            setAttribute("id", selfId)
            setAttribute("name", selfName)
            // El Desktop trata "android" como un dispositivo móvil emparejable; la TV es Android.
            setAttribute("platform", "android")
            setAttribute("ip", localIpv4() ?: "")
            setAttribute("version", "1")
        }
        val l = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(i: NsdServiceInfo) {}
            override fun onRegistrationFailed(i: NsdServiceInfo, code: Int) {}
            override fun onServiceUnregistered(i: NsdServiceInfo) {}
            override fun onUnregistrationFailed(i: NsdServiceInfo, code: Int) {}
        }
        regListener = l
        try { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, l) } catch (_: Exception) {}
    }

    private fun discover() {
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(t: String) {}
            override fun onStartDiscoveryFailed(t: String, code: Int) {}
            override fun onStopDiscoveryFailed(t: String, code: Int) {}
            override fun onDiscoveryStopped(t: String) {}
            override fun onServiceFound(i: NsdServiceInfo) {
                if (i.serviceName == mySvcName) return
                synchronized(this@Nsd) { queue.addLast(i) }
                next()
            }

            override fun onServiceLost(i: NsdServiceInfo) {
                synchronized(this@Nsd) {
                    peers.remove(i.serviceName)
                    onPeers(peers.values.toList())
                }
            }
        }
        discListener = l
        try { nsd.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, l) } catch (_: Exception) {}
    }

    @Synchronized
    private fun next() {
        if (resolving) return
        val i = queue.removeFirstOrNull() ?: return
        resolving = true
        try {
            @Suppress("DEPRECATION")
            nsd.resolveService(i, object : NsdManager.ResolveListener {
                override fun onResolveFailed(s: NsdServiceInfo, code: Int) { done() }
                override fun onServiceResolved(s: NsdServiceInfo) {
                    val attrs = s.attributes
                    fun attr(k: String) = attrs[k]?.toString(Charsets.UTF_8).orEmpty()
                    val id = attr("id").ifEmpty { s.serviceName }
                    if (id != selfId) {
                        val host = attr("ip").ifEmpty { s.host?.hostAddress.orEmpty() }
                        if (host.isNotEmpty() && s.port > 0) {
                            synchronized(this@Nsd) {
                                peers[s.serviceName] = Peer(id, attr("name").ifEmpty { s.serviceName }, attr("platform").ifEmpty { "unknown" }, host, s.port)
                                onPeers(peers.values.toList())
                            }
                        }
                    }
                    done()
                }
            })
        } catch (e: Exception) {
            done()
        }
    }

    @Synchronized
    private fun done() {
        resolving = false
        next()
    }
}
