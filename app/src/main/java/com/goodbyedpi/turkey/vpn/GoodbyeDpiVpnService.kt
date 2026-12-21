package com.goodbyedpi.turkey.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import com.goodbyedpi.turkey.MainActivity
import com.goodbyedpi.turkey.R
import com.goodbyedpi.turkey.core.TProxyService
import com.goodbyedpi.turkey.model.TurkeyPresets
import java.io.File
import java.io.IOException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class GoodbyeDpiVpnService : VpnService() {

    companion object {
        const val ACTION_START = "com.goodbyedpi.turkey.ACTION_START"
        const val ACTION_STOP = "com.goodbyedpi.turkey.ACTION_STOP"
        const val EXTRA_ARGS = "extra_args"
        const val EXTRA_DNS = "extra_dns"
        const val EXTRA_PRESET_NAME = "extra_preset_name"

        private const val CHANNEL_ID = "goodbyedpi_vpn_channel"
        private const val NOTIFICATION_ID = 1001
        private const val PROXY_HOST = "127.0.0.1"
        private const val PROXY_PORT = 1080
        private const val TAG = "GoodbyeDpiVpnService"
    }

    private class Connection(val presetName: String, val dns: String) {
        val stop = CountDownLatch(1)
        val isStopping: Boolean get() = stop.count == 0L
        val dnsLabel: String get() = if (dns == TurkeyPresets.SYSTEM_DNS) TurkeyPresets.SYSTEM_DNS_LABEL else dns
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private var connection: Connection? = null
    private var latestStartId = 0
    private var destroyed = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        when (intent?.action) {
            ACTION_STOP -> requestStop()
            ACTION_START -> {
                val args = intent.getStringExtra(EXTRA_ARGS).orEmpty().trim()
                val dns = intent.getStringExtra(EXTRA_DNS).orEmpty().ifBlank { TurkeyPresets.SYSTEM_DNS }
                val presetName = intent.getStringExtra(EXTRA_PRESET_NAME).orEmpty().ifBlank { "Varsayılan" }
                startVpn(args, Connection(presetName, dns))
            }
            else -> if (connection == null) stopSelfResult(startId)
        }
        return START_NOT_STICKY
    }

    private fun startVpn(rawArgs: String, next: Connection) {
        connection?.stop?.countDown()
        connection = next

        try {
            createNotificationChannel()
            val notification = buildNotification("Bağlanıyor: ${next.presetName}")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: RuntimeException) {
            finishConnection(next, e)
            return
        }

        VpnState.updateState(ConnectionState.CONNECTING, next.presetName, next.dnsLabel)
        VpnState.log("Başlatılıyor: ${next.presetName} (DNS: ${next.dnsLabel})")

        executor.execute {
            val failure = try {
                runVpn(rawArgs, next)
                null
            } catch (e: Exception) {
                e
            } catch (e: LinkageError) {
                e
            }
            mainHandler.post { finishConnection(next, failure) }
        }
    }

    private fun runVpn(rawArgs: String, current: Connection) {
        if (current.isStopping) return

        val dnsServers = getDnsServers(current.dns)
        val activeDns = dnsServers.joinToString(", ")
        val proxy = startCiadpi(rawArgs)
        try {
            if (!waitForProxyReady(proxy, current)) return

            val configFile = File(cacheDir, "tproxy.conf")
            configFile.writeText(
                """
                tunnel:
                  mtu: 1500
                socks5:
                  port: $PROXY_PORT
                  address: '$PROXY_HOST'
                  udp: 'udp'
                misc:
                  task-stack-size: 81920
                """.trimIndent()
            )
            if (current.isStopping) return

            val builder = Builder()
                .setSession("GoodbyeDPI Türkiye")
                .setMtu(1500)
                .addAddress("10.1.10.1", 32)
                .addRoute("0.0.0.0", 0)
                .addDisallowedApplication(packageName)
            dnsServers.forEach { builder.addDnsServer(it) }
            val tun = builder.establish()
                ?: error("VPN arayüzü oluşturulamadı (izin verilmemiş olabilir).")

            tun.use {
                if (current.isStopping) return

                check(TProxyService.TProxyStartService(configFile.absolutePath, it.fd)) {
                    "Yerel tünel başlatılamadı."
                }
                try {
                    check(TProxyService.TProxyIsRunning()) { "Yerel tünel beklenmedik şekilde durdu." }
                    mainHandler.post {
                        if (connection === current && !current.isStopping) {
                            VpnState.updateState(ConnectionState.CONNECTED, current.presetName, activeDns)
                            VpnState.log("Bağlandı! Yerel tünel aktif ($PROXY_HOST:$PROXY_PORT).")
                            updateNotification("Aktif: ${current.presetName} • DNS $activeDns")
                        }
                    }
                    while (!current.stop.await(1, TimeUnit.SECONDS)) {
                        checkProxyProcess(proxy)
                        check(TProxyService.TProxyIsRunning()) { "Yerel tünel beklenmedik şekilde durdu." }
                    }
                } finally {
                    TProxyService.TProxyStopService()
                }
            }
        } finally {
            proxy.destroy()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !proxy.waitFor(500, TimeUnit.MILLISECONDS)) {
                proxy.destroyForcibly().waitFor()
            }
        }
    }

    private fun getDnsServers(selection: String): List<String> {
        if (selection != TurkeyPresets.SYSTEM_DNS) return listOf(selection)

        val connectivity = getSystemService(ConnectivityManager::class.java)
        val dnsServers = connectivity.getLinkProperties(connectivity.activeNetwork)?.dnsServers.orEmpty()
            .filterIsInstance<Inet4Address>()
            .mapNotNull { it.hostAddress }
            .distinct()
        check(dnsServers.isNotEmpty()) { "Etkin ağda IPv4 DNS sunucusu yok. Listeden bir DNS seçin." }
        return dnsServers
    }

    private fun startCiadpi(rawArgs: String): Process {
        val binary = File(applicationInfo.nativeLibraryDir, "libciadpi.so")
        if (!binary.exists()) {
            throw IllegalStateException("libciadpi.so bulunamadı: ${binary.absolutePath}")
        }

        val command = mutableListOf(
            binary.absolutePath,
            "--ip", PROXY_HOST,
            "--port", PROXY_PORT.toString()
        )
        if (rawArgs.isNotBlank()) {
            command.addAll(rawArgs.split(Regex("\\s+")).filter { it.isNotBlank() })
        }

        VpnState.log("Motor parametreleri: ${command.drop(1).joinToString(" ")}")

        val process = ProcessBuilder(command).redirectErrorStream(true).start()

        thread(name = "ciadpi-output") {
            try {
                process.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        val text = line.trim()
                        if (text.isNotEmpty()) {
                            VpnState.log("ciadpi: $text")
                        }
                    }
                }
            } catch (_: IOException) {
                // The stream may be closed when the process is stopped.
            }
        }
        return process
    }

    private fun waitForProxyReady(process: Process, current: Connection): Boolean {
        repeat(25) {
            if (current.isStopping) return false
            checkProxyProcess(process)

            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(PROXY_HOST, PROXY_PORT), 200)
                }
                checkProxyProcess(process)
                return !current.isStopping
            } catch (_: IOException) {
                if (current.stop.await(150, TimeUnit.MILLISECONDS)) return false
            }
        }
        checkProxyProcess(process)
        error("Yerel SOCKS5 proxy ($PROXY_HOST:$PROXY_PORT) yanıt vermedi.")
    }

    private fun checkProxyProcess(process: Process) {
        val exitCode = try {
            process.exitValue()
        } catch (_: IllegalThreadStateException) {
            return
        }
        error("ciadpi motoru durdu (çıkış kodu: $exitCode).")
    }

    private fun requestStop() {
        val current = connection
        if (current == null) {
            stopSelf()
            return
        }
        VpnState.log("Bağlantı kesiliyor...")
        current.stop.countDown()
    }

    private fun finishConnection(current: Connection, failure: Throwable?) {
        if (connection !== current) return
        connection = null
        if (failure != null && !current.isStopping) {
            Log.e(TAG, "VPN connection failed", failure)
            VpnState.log("Hata: ${failure.message ?: failure.javaClass.simpleName}")
            VpnState.updateState(ConnectionState.ERROR, current.presetName, current.dnsLabel)
        } else {
            VpnState.updateState(ConnectionState.DISCONNECTED)
            VpnState.log("Bağlantı kesildi.")
        }
        stopSelfResult(latestStartId)
    }

    override fun onRevoke() {
        mainHandler.post {
            if (!destroyed) requestStop()
        }
    }

    override fun onDestroy() {
        destroyed = true
        connection?.let {
            it.stop.countDown()
            connection = null
            VpnState.updateState(ConnectionState.DISCONNECTED)
        }
        executor.shutdown()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "GoodbyeDPI Türkiye Bağlantısı",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(contentText: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, GoodbyeDpiVpnService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(contentText)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Durdur", stopIntent)
            .build()
    }

    private fun updateNotification(contentText: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(contentText))
    }
}
