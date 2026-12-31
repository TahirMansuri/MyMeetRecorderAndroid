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
import java.util.concurrent.TimeUnit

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
        if (!connectTls(context, 20_000)) throw IOException("फ़ोन से जुड़ाव नहीं बना")
        val answer = run("pm grant ${context.packageName} ${Manifest.permission.WRITE_SECURE_SETTINGS}")
        if (!Switches.allowed(context)) throw IOException("इजाज़त नहीं मिली: $answer")
        listenOnPort()
    }

    /** Until the next restart, the phone then accepts connections from itself without Wi-Fi. */
    private fun listenOnPort() {
        try { openStream("tcpip:$PORT").use { readAll(it) } } catch (_: IOException) { }
        close()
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
            if (!connectTls(context, 25_000)) throw IOException("Wireless debugging से जुड़ाव नहीं बना")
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

    fun close() { try { disconnect() } catch (_: Exception) { } }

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
