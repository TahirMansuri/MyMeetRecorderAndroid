package io.github.tahirmansuri.meetrecorder

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.AdbStream
import io.github.muntashirakon.adb.android.AdbMdns
import io.github.tahirmansuri.meetrecorder.shell.SoundPipe
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** The phone's own debugging service, reached from inside the phone. */
class AdbLink private constructor(private val context: Context) : AbsAdbConnectionManager() {
    private val key: PrivateKey
    private val proof: Certificate

    init {
        val keyFile = File(context.filesDir, "adb.key")
        val proofFile = File(context.filesDir, "adb.crt")
        if (!keyFile.exists() || !proofFile.exists()) {
            val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            val name = X500Name("CN=Meet Recorder")
            val now = System.currentTimeMillis()
            val holder = JcaX509v3CertificateBuilder(name, BigInteger.valueOf(now), Date(now - 86_400_000L),
                Date(now + 20L * 365 * 86_400_000L), name, pair.public)
                .build(JcaContentSignerBuilder("SHA256withRSA").build(pair.private))
            proofFile.writeBytes(holder.encoded)
            keyFile.writeBytes(pair.private.encoded)
        }
        key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
        proof = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(proofFile.readBytes()))
        setApi(Build.VERSION.SDK_INT)
        setTimeout(30, TimeUnit.SECONDS)        // also the time to answer "Allow debugging?"
    }

    override fun getPrivateKey() = key
    override fun getCertificate() = proof
    override fun getDeviceName() = "Meet Recorder"

    private fun run(command: String): String =
        openStream("exec:$command").use { stream -> readAll(stream) }

    private fun readAll(stream: AdbStream): String {
        val text = StringBuilder()
        val bytes = ByteArray(4096)
        try {
            while (true) {
                val count = stream.read(bytes, 0, bytes.size)
                if (count < 0) break
                text.append(String(bytes, 0, count))
            }
        } catch (_: IOException) {
            // The other side closes the stream when it is done.
        }
        return text.toString()
    }

    /** The first connection, straight after pairing. Leaves the phone ready for recordings without Wi-Fi. */
    fun finishPairing() {
        connectWireless()
        val answer = run("pm grant ${context.packageName} ${Manifest.permission.WRITE_SECURE_SETTINGS}")
        Now.note("grant: ${answer.trim().ifEmpty { "ok" }}")
        if (!Switches.allowed(context)) throw IOException("इजाज़त नहीं मिली: $answer")
        // The setup is complete here. If the port fails, the first recording tries it again.
        try { listenOnPort() } catch (error: Exception) { Now.note("port: $error") }
    }

    /** Connects over Wireless debugging. Its port is different every time it is turned on. */
    private fun connectWireless() {
        var problem = "Wireless debugging का पोर्ट नहीं मिला"
        try {
            for (attempt in 1..3) {
                if (Settings.Global.getInt(context.contentResolver, "adb_wifi_enabled", 0) != 1) {
                    throw IOException("Wireless debugging बंद है। उसे ऑन करके फिर कोशिश करें।")
                }
                // Some phones do not announce the port, so look for it on the phone itself first.
                val ports = openPorts()
                Now.note("open ports: ${ports.joinToString(" ")}")
                for (port in ports + announcedPorts()) {
                    for (host in listOf("127.0.0.1") + ownAddresses()) {
                        try {
                            leave()
                            setTimeout(6, TimeUnit.SECONDS)
                            if (connect(host, port)) {
                                Now.note("connected on port $port")
                                return
                            }
                            problem = "फ़ोन ने जवाब नहीं दिया"
                        } catch (error: Exception) {
                            problem = error.message ?: error.javaClass.simpleName
                        }
                        Now.note("port $port at ${if (host == "127.0.0.1") "home" else "wifi"}: $problem")
                    }
                }
                Thread.sleep(1500)
            }
        } finally {
            setTimeout(30, TimeUnit.SECONDS)
        }
        throw IOException(problem)
    }

    /** Ports of this phone, and of nothing else, on which something is listening. */
    private fun openPorts(): List<Int> {
        val found = java.util.concurrent.ConcurrentSkipListSet<Int>()
        val next = java.util.concurrent.atomic.AtomicInteger(30_000)
        val home = java.net.InetAddress.getByName("127.0.0.1")
        List(16) {
            thread {
                while (true) {
                    val port = next.getAndIncrement()
                    if (port > 61_000) break
                    try {
                        java.net.Socket().use { it.connect(java.net.InetSocketAddress(home, port), 300) }
                        found += port
                    } catch (_: IOException) { }
                }
            }
        }.forEach { it.join() }
        return found.toList()
    }

    private fun announcedPorts(): List<Int> {
        val found = LinkedBlockingQueue<Int>()
        val finder = AdbMdns(context, AdbMdns.SERVICE_TYPE_TLS_CONNECT) { _, port -> if (port > 0) found.offer(port) }
        return try {
            finder.start()
            listOfNotNull(found.poll(5, TimeUnit.SECONDS))
        } catch (_: Exception) {
            emptyList()
        } finally {
            try { finder.stop() } catch (_: Exception) { }
        }
    }

    private fun ownAddresses(): List<String> = try {
        java.net.NetworkInterface.getNetworkInterfaces().toList().filter { it.name.startsWith("wlan") }
            .flatMap { it.inetAddresses.toList() }.filterIsInstance<java.net.Inet4Address>().mapNotNull { it.hostAddress }
    } catch (_: Exception) { emptyList() }

    /** Until the next restart, the phone then accepts connections from itself without Wi-Fi. */
    private fun listenOnPort() {
        try { openStream("tcpip:$PORT").use { readAll(it) } } catch (_: IOException) { }
        leave()
        reach(10) || throw IOException("फ़ोन ने पोर्ट नहीं खोला")
    }

    private fun reach(seconds: Int): Boolean {
        val end = System.nanoTime() + seconds * 1_000_000_000L
        while (true) {
            try {
                if (isConnected || connect("127.0.0.1", PORT)) return true
            } catch (_: Exception) { }
            if (System.nanoTime() > end) return false
            Thread.sleep(500)
        }
    }

    /** Connects for a recording and starts the listener. Developer options must be on. */
    fun openSound(microphone: Int): AdbStream {
        if (!reach(6)) {
            // After a restart the phone has forgotten the port. Wi-Fi is needed once to set it again.
            if (!onWifi()) throw IOException("फ़ोन रीस्टार्ट होने के बाद पहली रिकॉर्डिंग के समय Wi-Fi से जुड़े रहना ज़रूरी है। " +
                "किसी भी Wi-Fi से जुड़कर फिर कोशिश करें।")
            Settings.Global.putInt(context.contentResolver, "adb_wifi_enabled", 1)
            connectWireless()
            listenOnPort()
            Settings.Global.putInt(context.contentResolver, "adb_wifi_enabled", 0)
        }
        val apk = context.applicationInfo.sourceDir
        return openStream("exec:CLASSPATH=$apk app_process /system/bin ${SoundPipe::class.java.name} $microphone 2>/dev/null")
    }

    private fun onWifi(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        return manager.allNetworks.any { manager.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
    }

    fun leave() { try { disconnect() } catch (_: Exception) { } }

    companion object {
        private const val PORT = 5555
        @Volatile private var one: AdbLink? = null
        fun get(context: Context): AdbLink = one ?: synchronized(this) {
            one ?: AdbLink(context.applicationContext).also { one = it }
        }
    }
}

/** Turns Developer options and debugging on for a recording, and puts them back afterwards. */
object Switches {
    private val names = listOf("development_settings_enabled", "adb_enabled", "adb_wifi_enabled")
    private fun store(context: Context) = context.getSharedPreferences("switches", Context.MODE_PRIVATE)

    fun allowed(context: Context) =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    private fun read(context: Context, name: String) = Settings.Global.getInt(context.contentResolver, name, 0)
    fun areOn(context: Context) = read(context, "development_settings_enabled") == 1 || read(context, "adb_enabled") == 1

    fun turnOn(context: Context) {
        val store = store(context)
        if (!store.contains("adb_enabled")) {       // left over from a recording that was cut off: keep the older values
            store.edit().apply { names.forEach { putInt(it, read(context, it)) } }.commit()
        }
        for (name in names.take(2)) Settings.Global.putInt(context.contentResolver, name, 1)
    }

    fun restore(context: Context) {
        val store = store(context)
        if (!allowed(context) || !store.contains("adb_enabled")) return
        for (name in names.reversed()) Settings.Global.putInt(context.contentResolver, name, store.getInt(name, 0))
        store.edit().clear().commit()
    }

    fun turnOff(context: Context) {
        store(context).edit().clear().commit()
        if (allowed(context)) for (name in names.reversed()) Settings.Global.putInt(context.contentResolver, name, 0)
    }
}
