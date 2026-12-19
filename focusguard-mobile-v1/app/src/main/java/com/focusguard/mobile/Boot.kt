package com.focusguard.mobile
import android.content.*
import android.net.VpnService

class Boot : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (Store.anyLock(c) && VpnService.prepare(c) == null) c.startService(Intent(c, DnsVpn::class.java))
    }
}
