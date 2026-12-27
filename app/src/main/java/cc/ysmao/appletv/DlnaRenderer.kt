package cc.ysmao.appletv

import android.content.Context
import android.net.wifi.WifiManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.URL
import java.net.HttpURLConnection

data class DlnaDevice(
    val name: String,
    val location: String,
    val controlUrl: String,
    val serviceType: String
)

data class DlnaPlaybackStatus(
    val state: String,
    val positionMs: Long,
    val durationMs: Long
)

object DlnaRenderer {
    suspend fun discover(context: Context): List<DlnaDevice> = withContext(Dispatchers.IO) {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val lock = wifi.createMulticastLock("AppleTV-DLNA").apply { setReferenceCounted(false); acquire() }
        try {
            val request = (
                "M-SEARCH * HTTP/1.1\r\n" +
                "HOST: 239.255.255.250:1900\r\n" +
                "MAN: \"ssdp:discover\"\r\n" +
                "MX: 3\r\n" +
                "ST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n\r\n"
            ).toByteArray()
            val found = linkedMapOf<String, DlnaDevice>()
            DatagramSocket().use { socket ->
                socket.soTimeout = 400
                val target = InetAddress.getByName("239.255.255.250")
                val until = System.currentTimeMillis() + 6500
                var nextSearchAt = 0L
                while (System.currentTimeMillis() < until) {
                    val now = System.currentTimeMillis()
                    // Repeat M-SEARCH so a delayed or dropped multicast request does not
                    // make an otherwise available renderer disappear from the device list.
                    if (now >= nextSearchAt) {
                        socket.send(DatagramPacket(request, request.size, target, 1900))
                        nextSearchAt = now + 1500
                    }
                    try {
                        val buf = ByteArray(8192)
                        val packet = DatagramPacket(buf, buf.size)
                        socket.receive(packet)
                        val headers = String(packet.data, 0, packet.length, Charsets.UTF_8)
                        val location = Regex("(?im)^LOCATION:\\s*(.+?)\\s*$").find(headers)?.groupValues?.get(1) ?: continue
                        if (found.containsKey(location)) continue
                        runCatching { readDevice(location, packet.address) }.getOrNull()?.let { found[location] = it }
                    } catch (_: java.net.SocketTimeoutException) { }
                }
            }
            found.values.toList()
        } finally {
            runCatching { lock.release() }
        }
    }

    private fun readDevice(location: String, sender: InetAddress): DlnaDevice {
        require(sender.isSiteLocalAddress || sender.isLinkLocalAddress) { "Non-local SSDP sender" }
        val locationUrl = URL(location)
        require(locationUrl.protocol.equals("http", true) && locationUrl.userInfo == null && locationUrl.host.isNotBlank()) {
            "Invalid DLNA location"
        }
        val senderHost = sender.hostAddress.substringBefore('%')
        val resolvedSender = InetAddress.getAllByName(locationUrl.host)
            .any { it.hostAddress.substringBefore('%').equals(senderHost, true) }
        require(resolvedSender) { "DLNA location does not match SSDP sender" }

        val conn = locationUrl.openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = false
        conn.connectTimeout = 3500
        conn.readTimeout = 3500
        val xml = try {
            require(conn.responseCode in 200..299) { "Invalid DLNA description response" }
            conn.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= 1024 * 1024) { "DLNA description is too large" }
                    output.write(buffer, 0, count)
                }
                output.toString(Charsets.UTF_8.name())
            }
        } finally {
            conn.disconnect()
        }
        val name = tag(xml, "friendlyName") ?: "智能电视"
        val service = Regex("(?is)<service>\\s*.*?<serviceType>(urn:schemas-upnp-org:service:AVTransport:[^<]+)</serviceType>\\s*.*?<controlURL>([^<]+)</controlURL>.*?</service>")
            .find(xml) ?: throw IllegalStateException("No AVTransport")
        val serviceType = service.groupValues[1]
        val control = service.groupValues[2].trim()
        val controlUrlObject = URL(locationUrl, control)
        require(controlUrlObject.protocol.equals("http", true) &&
            controlUrlObject.host.equals(locationUrl.host, true) &&
            controlUrlObject.userInfo == null) { "Invalid DLNA control URL" }
        return DlnaDevice(name, locationUrl.toString(), controlUrlObject.toString(), serviceType)
    }

    private fun tag(xml: String, name: String): String? =
        Regex("(?is)<$name[^>]*>(.*?)</$name>").find(xml)?.groupValues?.get(1)
            ?.replace("&amp;", "&")?.replace("&lt;", "<")?.replace("&gt;", ">")?.trim()

    suspend fun play(device: DlnaDevice, mediaUrl: String, title: String) = withContext(Dispatchers.IO) {
        val metadata = """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/"><item id="0" parentID="-1" restricted="1"><dc:title>${escape(title)}</dc:title><upnp:class>object.item.videoItem</upnp:class><res protocolInfo="http-get:*:video/mp4:DLNA.ORG_OP=01">${escape(mediaUrl)}</res></item></DIDL-Lite>"""
        soap(device, "SetAVTransportURI", "<InstanceID>0</InstanceID><CurrentURI>${escape(mediaUrl)}</CurrentURI><CurrentURIMetaData>${escape(metadata)}</CurrentURIMetaData>")
        soap(device, "Play", "<InstanceID>0</InstanceID><Speed>1</Speed>")
    }

    suspend fun stop(device: DlnaDevice) = withContext(Dispatchers.IO) {
        soap(device, "Stop", "<InstanceID>0</InstanceID>")
    }

    suspend fun playbackStatus(device: DlnaDevice): DlnaPlaybackStatus = withContext(Dispatchers.IO) {
        val transport = soap(device, "GetTransportInfo", "<InstanceID>0</InstanceID>")
        val position = soap(device, "GetPositionInfo", "<InstanceID>0</InstanceID>")
        fun timeMs(value: String?): Long {
            val parts = value.orEmpty().trim().split(":")
            if (parts.size != 3) return 0L
            val h = parts[0].toLongOrNull() ?: return 0L
            val m = parts[1].toLongOrNull() ?: return 0L
            val seconds = parts[2].toDoubleOrNull() ?: return 0L
            return ((h * 3600 + m * 60) * 1000L + (seconds * 1000.0).toLong()).coerceAtLeast(0L)
        }
        DlnaPlaybackStatus(
            state = tag(transport, "CurrentTransportState").orEmpty().uppercase(),
            positionMs = timeMs(tag(position, "RelTime")),
            durationMs = timeMs(tag(position, "TrackDuration"))
        )
    }

    private fun soap(device: DlnaDevice, action: String, args: String): String {
        val location = URL(device.location)
        val controlUrl = URL(device.controlUrl)
        require(location.protocol.equals("http", true) &&
            controlUrl.protocol.equals("http", true) &&
            location.host.equals(controlUrl.host, true) &&
            location.userInfo == null && controlUrl.userInfo == null) { "Invalid DLNA control target" }
        val body = """<?xml version="1.0" encoding="utf-8"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body><u:$action xmlns:u="${device.serviceType}">$args</u:$action></s:Body></s:Envelope>"""
        val conn = controlUrl.openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = false
        conn.requestMethod = "POST"
        conn.connectTimeout = 5000
        conn.readTimeout = 5000
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
        conn.setRequestProperty("SOAPAction", "\" ${device.serviceType}#$action\"".trim())
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        if (code !in 200..299) {
            val error = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            conn.disconnect()
            throw IllegalStateException("电视返回错误 $code: $error")
        }
        val response = try {
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
        return response
    }

    private fun escape(value: String): String = value
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;").replace("'", "&apos;")
}
