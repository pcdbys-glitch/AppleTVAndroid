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
                socket.soTimeout = 450
                val target = InetAddress.getByName("239.255.255.250")
                socket.send(DatagramPacket(request, request.size, target, 1900))
                val until = System.currentTimeMillis() + 4500
                while (System.currentTimeMillis() < until) {
                    try {
                        val buf = ByteArray(8192)
                        val packet = DatagramPacket(buf, buf.size)
                        socket.receive(packet)
                        val headers = String(packet.data, 0, packet.length, Charsets.UTF_8)
                        val location = Regex("(?im)^LOCATION:\\s*(.+?)\\s*$").find(headers)?.groupValues?.get(1) ?: continue
                        if (found.containsKey(location)) continue
                        runCatching { readDevice(location) }.getOrNull()?.let { found[location] = it }
                    } catch (_: java.net.SocketTimeoutException) { }
                }
            }
            found.values.toList()
        } finally {
            runCatching { lock.release() }
        }
    }

    private fun readDevice(location: String): DlnaDevice {
        val conn = URL(location).openConnection() as HttpURLConnection
        conn.connectTimeout = 3500
        conn.readTimeout = 3500
        val xml = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()
        val name = tag(xml, "friendlyName") ?: "智能电视"
        val service = Regex("(?is)<service>\\s*.*?<serviceType>(urn:schemas-upnp-org:service:AVTransport:[^<]+)</serviceType>\\s*.*?<controlURL>([^<]+)</controlURL>.*?</service>")
            .find(xml) ?: throw IllegalStateException("No AVTransport")
        val serviceType = service.groupValues[1]
        val control = service.groupValues[2]
        val controlUrl = URL(URL(location), control).toString()
        return DlnaDevice(name, location, controlUrl, serviceType)
    }

    private fun tag(xml: String, name: String): String? =
        Regex("(?is)<$name[^>]*>(.*?)</$name>").find(xml)?.groupValues?.get(1)
            ?.replace("&amp;", "&")?.replace("&lt;", "<")?.replace("&gt;", ">")?.trim()

    suspend fun play(device: DlnaDevice, mediaUrl: String, title: String) = withContext(Dispatchers.IO) {
        val metadata = """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/"><item id="0" parentID="-1" restricted="1"><dc:title>${escape(title)}</dc:title><upnp:class>object.item.videoItem</upnp:class><res protocolInfo="http-get:*:video/mp4:DLNA.ORG_OP=01">${escape(mediaUrl)}</res></item></DIDL-Lite>"""
        soap(device, "SetAVTransportURI", "<InstanceID>0</InstanceID><CurrentURI>${escape(mediaUrl)}</CurrentURI><CurrentURIMetaData>${escape(metadata)}</CurrentURIMetaData>")
        soap(device, "Play", "<InstanceID>0</InstanceID><Speed>1</Speed>")
    }

    private fun soap(device: DlnaDevice, action: String, args: String) {
        val body = """<?xml version="1.0" encoding="utf-8"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body><u:$action xmlns:u="${device.serviceType}">$args</u:$action></s:Body></s:Envelope>"""
        val conn = URL(device.controlUrl).openConnection() as HttpURLConnection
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
        conn.inputStream.close()
        conn.disconnect()
    }

    private fun escape(value: String): String = value
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;").replace("'", "&apos;")
}
