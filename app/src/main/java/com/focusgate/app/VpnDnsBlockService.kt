package com.focusgate.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.system.OsConstants
import android.content.pm.ServiceInfo
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/**
 * A local DNS filtering VPN.
 *
 * Ordinary internet traffic keeps using Android's normal network route.
 * UDP DNS queries sent to the private DNS endpoint are inspected and either
 * answered locally as blocked or forwarded to Cloudflare. Direct traffic to a
 * fixed list of known public DNS resolver IPs is also routed into this TUN and
 * dropped, to cover common encrypted-DNS endpoints. That list is not exhaustive.
 * DNS question names are not logged and page content is never inspected.
 */
class VpnDnsBlockService : VpnService() {
    @Volatile private var tunnel: ParcelFileDescriptor? = null
    @Volatile private var worker: Thread? = null
    private val running = AtomicBoolean(false)
    private val dnsQueries = AtomicLong(0L)
    private val dnsBlocked = AtomicLong(0L)
    private val readinessHandler = Handler(Looper.getMainLooper())
    private val readinessHeartbeat = object : Runnable {
        override fun run() {
            if (running.get() && tunnel != null && worker?.isAlive == true) {
                FocusServiceReadiness.refreshVpnHeartbeat(this@VpnDnsBlockService)
                readinessHandler.postDelayed(this, FocusServiceReadiness.HEARTBEAT_INTERVAL_MS)
            } else {
                FocusServiceReadiness.markVpnStopped(this@VpnDnsBlockService)
            }
        }
    }

    private fun startReadinessHeartbeat() {
        readinessHandler.removeCallbacks(readinessHeartbeat)
        readinessHandler.post(readinessHeartbeat)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopTunnel()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        if (!FocusRuntimeManager.isEnabled(this)) {
            stopTunnel()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        if (VpnService.prepare(this) != null) {
            // Consent may be revoked while a stale active flag remains in
            // SharedPreferences. Clear it before the UI or scheduled sessions
            // can claim that website filtering is running.
            stopTunnel()
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                .putBoolean(FocusProfileVpnController.KEY_CONSENT_NEEDED, true)
                .apply()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        if (running.get() && worker?.isAlive == true && tunnel != null) {
            FocusServiceReadiness.markVpnActive(this)
            startReadinessHeartbeat()
            return START_STICKY
        }
        if (running.get() || tunnel != null) stopTunnel()
        // Clear persisted readiness before attempting to create a new TUN.
        FocusServiceReadiness.markVpnStarting(this)

        createNotificationChannel()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIFICATION_ID,
                buildNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, buildNotification())
        }

        val established = try {
            val builder = Builder()
                .setSession("FocusGate · حظر المواقع")
                // The packet worker uses blocking FileInputStream.read().
                .setBlocking(true)
                // Keep all unrelated internet traffic on Android's normal route.
                .allowFamily(OsConstants.AF_INET6)
                .setMtu(1500)
                .addAddress(VPN_CLIENT_ADDRESS, 32)
                .addDnsServer(VPN_DNS_ADDRESS)
                .addRoute(VPN_DNS_ADDRESS, 32)
                .addAddress(VPN_CLIENT_IPV6_ADDRESS, 128)
                .addDnsServer(VPN_DNS_IPV6_ADDRESS)
                .addRoute(VPN_DNS_IPV6_ADDRESS, 128)

            // Capture direct connections to common public encrypted-DNS resolvers.
            // The packet worker intentionally drops these destinations, while
            // forwardDnsQuery() uses protect(socket) for the app's own upstream DNS.
            ENCRYPTED_DNS_IPV4_ENDPOINTS.forEach { builder.addRoute(it, 32) }
            ENCRYPTED_DNS_IPV6_ENDPOINTS.forEach { builder.addRoute(it, 128) }
            builder.establish()
        } catch (_: Exception) {
            null
        }

        if (established == null) {
            FocusServiceReadiness.markVpnStopped(this)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        tunnel = established
        running.set(true)
        dnsQueries.set(0L)
        dnsBlocked.set(0L)
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
            .putInt(KEY_DNS_QUERIES, 0)
            .putInt(KEY_DNS_BLOCKED, 0)
            .apply()

        // Publish the worker reference before it starts so an immediate read failure
        // cannot race with the assignment and leave a stale Thread reference.
        val dnsWorker = thread(name = "FocusGate-DNS", isDaemon = true, start = false) {
            processTunnel(established)
        }
        worker = dnsWorker
        dnsWorker.start()
        if (!dnsWorker.isAlive || !running.get() || tunnel !== established) {
            stopTunnel()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        FocusServiceReadiness.markVpnActive(this)
        startReadinessHeartbeat()
        return START_STICKY
    }

    private fun processTunnel(descriptor: ParcelFileDescriptor) {
        var input: FileInputStream? = null
        var output: FileOutputStream? = null
        val packetBuffer = ByteArray(32767)

        try {
            val inputStream = FileInputStream(descriptor.fileDescriptor)
            val outputStream = FileOutputStream(descriptor.fileDescriptor)
            input = inputStream
            output = outputStream

            while (running.get() && !Thread.currentThread().isInterrupted) {
                val length = inputStream.read(packetBuffer)
                // A negative result is EOF, not an empty packet. Continuing on -1
                // would spin forever and leave the VPN marked active without a worker.
                if (length < 0) break
                if (length == 0) continue

                val response = handleDnsPacket(packetBuffer, length) ?: continue
                if (running.get()) {
                    try {
                        synchronized(outputStream) {
                            outputStream.write(response)
                            outputStream.flush()
                        }
                    } catch (_: Exception) {
                        break
                    }
                }
            }
        } catch (_: Exception) {
            // The tunnel may be revoked, closed, or fail while a read is blocked.
        } finally {
            try { input?.close() } catch (_: Exception) {}
            try { output?.close() } catch (_: Exception) {}
            persistDnsCounters(force = true)

            // If the worker exits while the service still owns this tunnel, report
            // the VPN as stopped instead of leaving a false "active" state behind.
            if (running.get() && tunnel === descriptor) {
                running.set(false)
                tunnel = null
                worker = null
                try { descriptor.close() } catch (_: Exception) {}

                readinessHandler.post {
                    // A new start may have arrived before this callback was handled.
                    if (!running.get() && tunnel == null) {
                        readinessHandler.removeCallbacks(readinessHeartbeat)
                        FocusServiceReadiness.markVpnStopped(this@VpnDnsBlockService)
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else if (running.get() && tunnel != null && worker?.isAlive == true) {
                        startReadinessHeartbeat()
                    }
                }
            }
        }
    }

    private fun handleDnsPacket(packet: ByteArray, length: Int): ByteArray? {
        if (length < 28) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version == 6) return handleIpv6DnsPacket(packet, length)
        if (version != 4) return null
        val ipHeaderLength = (packet[0].toInt() and 0x0F) * 4
        if (ipHeaderLength !in 20..60 || length < ipHeaderLength + 8 + 12) return null
        if ((packet[9].toInt() and 0xFF) != IP_PROTOCOL_UDP) return null

        // Never parse bytes beyond the IPv4 datagram's declared boundary.
        // TUN reads may contain a larger backing buffer than the actual packet.
        val ipTotalLength = readU16(packet, 2)
        val declaredUdpLength = readU16(packet, ipHeaderLength + 4)
        if (!DnsIpPacketBounds.isValidIpv4(
                totalLength = ipTotalLength,
                headerLength = ipHeaderLength,
                udpLength = declaredUdpLength,
                packetLength = length
            )
        ) return null

        val fragment = readU16(packet, 6)
        if ((fragment and 0x3FFF) != 0) return null
        if (!packet.copyOfRange(16, 20).contentEquals(VPN_DNS_BYTES)) return null

        val udpOffset = ipHeaderLength
        val destinationPort = readU16(packet, udpOffset + 2)
        if (destinationPort != DNS_PORT) return null

        val udpLength = readU16(packet, udpOffset + 4)
        if (udpLength != declaredUdpLength) return null

        val dnsOffset = udpOffset + 8
        val dnsLength = udpLength - 8
        val query = packet.copyOfRange(dnsOffset, dnsOffset + dnsLength)
        if (query.size < 12 || (query[2].toInt() and 0x80) != 0) return null

        val questions = DnsQuestionParser.parse(query) ?: return null
        val blocked = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            .getStringSet(KEY_BLOCKED_DOMAINS, emptySet())?.toSet() ?: emptySet()
        val isBlocked = questions.hostnames.any { BlockedDomain.matches(it, blocked) }
        val totalQueries = dnsQueries.incrementAndGet()
        if (isBlocked) dnsBlocked.incrementAndGet()
        if (isBlocked || totalQueries % 4L == 0L) persistDnsCounters(force = isBlocked)

        val dnsResponse = if (isBlocked) {
            createNameError(query, questions.questionSectionEnd)
        } else {
            forwardDnsQuery(query)
        } ?: return null

        return buildIpv4UdpResponse(
            packet = packet,
            ipHeaderLength = ipHeaderLength,
            udpOffset = udpOffset,
            dnsResponse = dnsResponse
        )
    }

    /** Handles ordinary UDP DNS queries addressed to the local IPv6 DNS endpoint. */
    private fun handleIpv6DnsPacket(packet: ByteArray, length: Int): ByteArray? {
        // This intentionally handles the basic IPv6 + UDP form. Extension-header
        // chains and encrypted DNS transports are not parsed by this DNS-only VPN.
        if (length < 48 || (packet[6].toInt() and 0xFF) != IP_PROTOCOL_UDP) return null
        if (!packet.copyOfRange(24, 40).contentEquals(VPN_DNS_IPV6_BYTES)) return null

        // This handler supports only a basic IPv6 + UDP packet (no extension
        // headers), so the IPv6 payload length must exactly match the UDP length.
        val ipv6PayloadLength = readU16(packet, 4)
        val declaredUdpLength = readU16(packet, 44)
        if (!DnsIpPacketBounds.isValidIpv6(
                payloadLength = ipv6PayloadLength,
                udpLength = declaredUdpLength,
                packetLength = length
            )
        ) return null

        val udpOffset = 40
        if (readU16(packet, udpOffset + 2) != DNS_PORT) return null
        val udpLength = readU16(packet, udpOffset + 4)
        if (udpLength != declaredUdpLength) return null

        val dnsOffset = udpOffset + 8
        val query = packet.copyOfRange(dnsOffset, dnsOffset + udpLength - 8)
        if (query.size < 12 || (query[2].toInt() and 0x80) != 0) return null
        val questions = DnsQuestionParser.parse(query) ?: return null
        val blocked = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            .getStringSet(KEY_BLOCKED_DOMAINS, emptySet())?.toSet() ?: emptySet()
        val isBlocked = questions.hostnames.any { BlockedDomain.matches(it, blocked) }
        val totalQueries = dnsQueries.incrementAndGet()
        if (isBlocked) dnsBlocked.incrementAndGet()
        if (isBlocked || totalQueries % 4L == 0L) persistDnsCounters(force = isBlocked)

        val dnsResponse = if (isBlocked) {
            createNameError(query, questions.questionSectionEnd)
        } else {
            forwardDnsQuery(query)
        } ?: return null

        return buildIpv6UdpResponse(packet, dnsResponse)
    }

    private fun buildIpv6UdpResponse(packet: ByteArray, dnsResponse: ByteArray): ByteArray? {
        // Keep IPv6 DNS responses within the same conservative size cap as IPv4.
        // The tunnel MTU is 1500 bytes; oversized unfragmented IPv6 packets can
        // otherwise be delivered unreliably to the requesting application.
        if (dnsResponse.size > MAX_DNS_RESPONSE) return null

        val udpLength = 8 + dnsResponse.size
        if (udpLength > 65_535) return null

        // IPv6 requires a non-zero UDP checksum. Calculate it over the IPv6
        // pseudo-header followed by the complete UDP response.
        val pseudo = ByteArray(40 + udpLength)
        VPN_DNS_IPV6_BYTES.copyInto(pseudo, 0)
        packet.copyOfRange(8, 24).copyInto(pseudo, 16)
        writeU16(pseudo, 32, 0)
        writeU16(pseudo, 34, udpLength)
        pseudo[39] = IP_PROTOCOL_UDP.toByte()
        writeU16(pseudo, 40, DNS_PORT)
        writeU16(pseudo, 42, readU16(packet, 40))
        writeU16(pseudo, 44, udpLength)
        writeU16(pseudo, 46, 0)
        dnsResponse.copyInto(pseudo, 48)
        val udpChecksum = checksum(pseudo, 0, pseudo.size).let { if (it == 0) 0xFFFF else it }
        writeU16(pseudo, 46, udpChecksum)

        val response = ByteArray(40 + udpLength)
        response[0] = 0x60
        writeU16(response, 4, udpLength)
        response[6] = IP_PROTOCOL_UDP.toByte()
        response[7] = 64
        VPN_DNS_IPV6_BYTES.copyInto(response, 8)
        packet.copyOfRange(8, 24).copyInto(response, 24)
        pseudo.copyOfRange(40, pseudo.size).copyInto(response, 40)
        return response
    }

    private fun createNameError(query: ByteArray, questionEnd: Int): ByteArray {
        val question = query.copyOfRange(12, questionEnd)
        val response = ByteArray(12 + question.size)
        response[0] = query[0]
        response[1] = query[1]
        // QR=1, RD=1, RA=1, RCODE=3 (NXDOMAIN).
        response[2] = 0x81.toByte()
        response[3] = 0x83.toByte()
        // Preserve the complete QDCOUNT and question section when rejecting
        // any blocked name in a multi-question request.
        response[4] = query[4]
        response[5] = query[5]
        question.copyInto(response, 12)
        return response
    }

    private fun forwardDnsQuery(query: ByteArray): ByteArray? {
        var socket: DatagramSocket? = null
        return try {
            socket = DatagramSocket()
            if (!protect(socket)) return null
            socket.soTimeout = DNS_TIMEOUT_MS
            val resolver = InetAddress.getByName(UPSTREAM_DNS)
            // Connect the protected UDP socket to the selected resolver so the
            // kernel rejects datagrams from unrelated source addresses/ports.
            socket.connect(resolver, DNS_PORT)
            socket.send(DatagramPacket(query, query.size))
            val buffer = ByteArray(4096)
            val response = DatagramPacket(buffer, buffer.size)
            socket.receive(response)
            if (response.length < 12) return null
            // A resolver response must match the transaction ID and have QR=1.
            if (response.data[0] != query[0] || response.data[1] != query[1]) return null
            if ((response.data[2].toInt() and 0x80) == 0) return null
            response.data.copyOf(response.length)
        } catch (_: Exception) {
            null
        } finally {
            try { socket?.close() } catch (_: Exception) {}
        }
    }

    private fun buildIpv4UdpResponse(
        packet: ByteArray,
        ipHeaderLength: Int,
        udpOffset: Int,
        dnsResponse: ByteArray
    ): ByteArray? {
        if (dnsResponse.size > MAX_DNS_RESPONSE) return null

        val originalSourceIp = packet.copyOfRange(12, 16)
        val response = ByteArray(20 + 8 + dnsResponse.size)
        response[0] = 0x45
        response[1] = 0
        writeU16(response, 2, response.size)
        writeU16(response, 4, 0)
        writeU16(response, 6, 0)
        response[8] = 64
        response[9] = IP_PROTOCOL_UDP.toByte()
        // DNS server address is the destination address used on the TUN.
        VPN_DNS_BYTES.copyInto(response, 12)
        originalSourceIp.copyInto(response, 16)
        writeU16(response, 10, checksum(response, 0, 20))

        val udp = 20
        writeU16(response, udp, DNS_PORT)
        writeU16(response, udp + 2, readU16(packet, udpOffset))
        writeU16(response, udp + 4, 8 + dnsResponse.size)
        writeU16(response, udp + 6, 0) // UDP checksum is optional for IPv4.
        dnsResponse.copyInto(response, udp + 8)
        return response
    }

    private fun checksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var index = offset
        while (index + 1 < offset + length) {
            sum += readU16(data, index)
            index += 2
        }
        if (index < offset + length) sum += (data[index].toInt() and 0xFF) shl 8
        while ((sum ushr 16) != 0L) sum = (sum and 0xFFFF) + (sum ushr 16)
        return sum.inv().toInt() and 0xFFFF
    }

    private fun readU16(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

    private fun writeU16(data: ByteArray, offset: Int, value: Int) {
        data[offset] = (value ushr 8).toByte()
        data[offset + 1] = value.toByte()
    }

    private fun persistDnsCounters(force: Boolean = false) {
        val total = dnsQueries.get()
        if (!force && total % 4L != 0L) return
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
            .putInt(KEY_DNS_QUERIES, total.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            .putInt(KEY_DNS_BLOCKED, dnsBlocked.get().coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            .apply()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "حظر المواقع",
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this,
            41,
            Intent(this, WebsiteBlockerActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this,
            42,
            Intent(this, VpnDnsBlockService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("FocusGate · حظر المواقع مفعّل")
            .setContentText("تصفية أسماء النطاقات من قائمة الحظر على هذا الجهاز.")
            .setContentIntent(open)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "إيقاف الحظر", stop)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun stopTunnel() {
        readinessHandler.removeCallbacks(readinessHeartbeat)
        running.set(false)
        worker?.interrupt()
        worker = null
        try { tunnel?.close() } catch (_: Exception) {}
        tunnel = null
        persistDnsCounters(force = true)
        FocusServiceReadiness.markVpnStopped(this)
    }

    override fun onRevoke() {
        stopTunnel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopTunnel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.focusgate.app.START_DNS_BLOCK"
        const val ACTION_STOP = "com.focusgate.app.STOP_DNS_BLOCK"
        private const val PREFS_NAME = "focusgate_settings"
        private const val KEY_BLOCKED_DOMAINS = "blocked_sites"
        private const val KEY_VPN_ACTIVE = "site_vpn_active"
        private const val KEY_DNS_QUERIES = "site_dns_queries"
        private const val KEY_DNS_BLOCKED = "site_dns_blocked"
        private const val CHANNEL_ID = "site_block_vpn"
        private const val NOTIFICATION_ID = 4201
        private const val VPN_CLIENT_ADDRESS = "10.89.0.2"
        private const val VPN_DNS_ADDRESS = "10.89.0.1"
        private val VPN_DNS_BYTES = byteArrayOf(10, 89, 0, 1)
        private const val VPN_CLIENT_IPV6_ADDRESS = "fd89::2"
        private const val VPN_DNS_IPV6_ADDRESS = "fd89::1"
        private val VPN_DNS_IPV6_BYTES = byteArrayOf(
            0xFD.toByte(), 0x89.toByte(), 0, 0, 0, 0, 0, 0,
            0, 0, 0, 0, 0, 0, 0, 1
        )
        // Direct routes for fixed public encrypted-DNS resolver endpoints.
        // Packets to these addresses are intentionally dropped by the DNS-only TUN;
        // this covers common DoT/DoH/DoQ endpoints but is not an exhaustive list.
        private val ENCRYPTED_DNS_IPV4_ENDPOINTS = listOf(
            // Cloudflare
            "1.1.1.1", "1.0.0.1", "1.1.1.2", "1.0.0.2", "1.1.1.3", "1.0.0.3",
            // Google
            "8.8.8.8", "8.8.4.4",
            // Quad9
            "9.9.9.9", "149.112.112.112", "9.9.9.10", "149.112.112.10",
            "9.9.9.11", "149.112.112.11",
            // AdGuard DNS
            "94.140.14.14", "94.140.15.15", "94.140.14.15", "94.140.15.16",
            "94.140.14.140", "94.140.14.141",
            // Cisco OpenDNS, including its dedicated legacy DoH endpoints
            "208.67.222.222", "208.67.220.220", "208.67.222.123", "208.67.220.123",
            "208.67.222.2", "208.67.220.2", "146.112.41.5", "146.112.41.2",
            // CleanBrowsing
            "185.228.168.168", "185.228.169.168", "185.228.168.10", "185.228.169.11",
            "185.228.168.9", "185.228.169.9"
        )
        private val ENCRYPTED_DNS_IPV6_ENDPOINTS = listOf(
            // Cloudflare
            "2606:4700:4700::1111", "2606:4700:4700::1001",
            "2606:4700:4700::1112", "2606:4700:4700::1002",
            "2606:4700:4700::1113", "2606:4700:4700::1003",
            // Google
            "2001:4860:4860::8888", "2001:4860:4860::8844",
            // Quad9
            "2620:fe::fe", "2620:fe::9", "2620:fe::10", "2620:fe::fe:10",
            "2620:fe::11", "2620:fe::fe:11",
            // AdGuard DNS
            "2a10:50c0::ad1:ff", "2a10:50c0::ad2:ff",
            "2a10:50c0::bad1:ff", "2a10:50c0::bad2:ff",
            "2a10:50c0::1:ff", "2a10:50c0::2:ff",
            // Cisco OpenDNS standard, FamilyShield and Sandbox endpoints
            "2620:119:35::35", "2620:119:53::53",
            "2620:119:35::123", "2620:119:53::123",
            "2620:0:ccc::2", "2620:0:ccd::2",
            // CleanBrowsing family, adult and security endpoints
            "2a0d:2a00:1::", "2a0d:2a00:2::",
            "2a0d:2a00:1::1", "2a0d:2a00:2::1",
            "2a0d:2a00:1::2", "2a0d:2a00:2::2"
        )

        private const val UPSTREAM_DNS = "1.1.1.1"
        private const val DNS_PORT = 53
        private const val DNS_TIMEOUT_MS = 2500
        private const val IP_PROTOCOL_UDP = 17
        private const val MAX_DNS_RESPONSE = 1400
    }
}
