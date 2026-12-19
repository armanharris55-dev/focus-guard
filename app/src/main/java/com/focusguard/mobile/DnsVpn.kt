package com.focusguard.mobile
import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import java.io.*
import java.net.*
import java.util.concurrent.Executors

/** লোকাল DNS ফিল্টার: ব্লক করা ডোমেইনের উত্তর NXDOMAIN, বাকি 1.1.1.1-এ যায়। */
class DnsVpn : VpnService() {
    private var pfd: ParcelFileDescriptor? = null
    private var th: Thread? = null
    private val pool = Executors.newFixedThreadPool(8)
    private val fake = byteArrayOf(10, 111, 0, 2)

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        if (th?.isAlive != true) th = Thread { run() }.also { it.start() }
        return START_STICKY
    }
    override fun onDestroy() { pool.shutdownNow(); th?.interrupt(); pfd?.close() }

    private fun run() {
        val fd = Builder().setSession("Focus Guard").addAddress("10.111.0.1", 32)
            .addDnsServer("10.111.0.2").addRoute("10.111.0.2", 32).establish() ?: return
        pfd = fd
        val inp = FileInputStream(fd.fileDescriptor); val out = FileOutputStream(fd.fileDescriptor)
        val buf = ByteArray(32767)
        try {
            while (!Thread.interrupted()) {
                val n = inp.read(buf); if (n < 0) break; if (n < 28) continue
                val pkt = buf.copyOf(n); pool.execute { try { handle(pkt, out) } catch (_: Exception) {} }
            }
        } catch (_: IOException) {}
    }

    private fun handle(r: ByteArray, out: OutputStream) {
        if ((r[0].toInt() shr 4) != 4 || r[9].toInt() != 17) return
        val ihl = (r[0].toInt() and 15) * 4
        if (!r.copyOfRange(16, 20).contentEquals(fake)) return
        if (((r[ihl + 2].toInt() and 255) shl 8 or (r[ihl + 3].toInt() and 255)) != 53) return
        val q = r.copyOfRange(ihl + 8, r.size)
        val host = qname(q) ?: return
        val ans = if (Store.siteBlocked(this, host)) nx(q) else forward(q) ?: return
        val resp = wrap(r, ihl, ans)
        synchronized(out) { out.write(resp) }
    }

    private fun qname(q: ByteArray): String? {
        var i = 12; val sb = StringBuilder()
        while (i < q.size && q[i].toInt() != 0) {
            val l = q[i].toInt() and 255; if (i + 1 + l > q.size) return null
            sb.append(String(q, i + 1, l)).append('.'); i += l + 1
        }
        return sb.toString().trimEnd('.').ifEmpty { null }
    }
    private fun nx(q: ByteArray): ByteArray {
        var i = 12; while (i < q.size && q[i].toInt() != 0) i += (q[i].toInt() and 255) + 1
        val a = q.copyOf(minOf(q.size, i + 5))
        a[2] = 0x81.toByte(); a[3] = 0x83.toByte(); a[6] = 0; a[7] = 0; a[8] = 0; a[9] = 0; a[10] = 0; a[11] = 0
        return a
    }
    private fun forward(q: ByteArray): ByteArray? = DatagramSocket().use { s ->
        protect(s); s.soTimeout = 4000
        s.send(DatagramPacket(q, q.size, InetAddress.getByName("1.1.1.1"), 53))
        val b = ByteArray(4096); val p = DatagramPacket(b, b.size); s.receive(p); b.copyOf(p.length)
    }
    private fun wrap(req: ByteArray, ihl: Int, dns: ByteArray): ByteArray {
        val len = 28 + dns.size; val r = ByteArray(len)
        r[0] = 0x45; r[2] = (len shr 8).toByte(); r[3] = len.toByte(); r[8] = 64; r[9] = 17
        System.arraycopy(req, 16, r, 12, 4); System.arraycopy(req, 12, r, 16, 4)
        r[20] = req[ihl + 2]; r[21] = req[ihl + 3]; r[22] = req[ihl]; r[23] = req[ihl + 1]
        val ul = 8 + dns.size; r[24] = (ul shr 8).toByte(); r[25] = ul.toByte()
        System.arraycopy(dns, 0, r, 28, dns.size)
        var s = 0; for (i in 0 until 20 step 2) s += (r[i].toInt() and 255 shl 8) or (r[i + 1].toInt() and 255)
        while (s shr 16 != 0) s = (s and 0xFFFF) + (s shr 16)
        val c = s.inv() and 0xFFFF; r[10] = (c shr 8).toByte(); r[11] = c.toByte()
        return r
    }
}
