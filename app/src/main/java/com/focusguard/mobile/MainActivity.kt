package com.focusguard.mobile
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.VpnService
import android.os.*
import android.provider.Settings
import android.view.Gravity
import android.widget.*

class MainActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private val DAY = 86400000L
    private val appBoxes = mutableListOf<Pair<CheckBox, String>>()
    private val siteBoxes = mutableListOf<CheckBox>()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun title(t: String) = TextView(this).apply { text = t; textSize = 18f; setTypeface(null, android.graphics.Typeface.BOLD); setPadding(0, dp(18), 0, dp(6)) }
    private fun btn(t: String, f: () -> Unit) = Button(this).apply { text = t; setOnClickListener { f() } }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(24), dp(18), dp(24)) }
        setContentView(ScrollView(this).apply { addView(box) })
        box.addView(TextView(this).apply { text = "🛡 Focus Guard"; textSize = 26f; gravity = Gravity.CENTER })
        status = TextView(this).apply { setPadding(0, dp(10), 0, 0) }; box.addView(status)

        box.addView(title("১. প্রথমে চালু করুন"))
        box.addView(btn("অ্যাক্সেসিবিলিটি চালু করুন (অ্যাপ ব্লকের জন্য)") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        box.addView(btn("VPN অনুমতি দিন (সাইট ও ১৮+ ব্লকের জন্য)") { vpn() })

        box.addView(title("২. শাটডাউন মোড"))
        box.addView(TextView(this).apply { text = "ফোন, মেসেজ আর ঘড়ি ছাড়া সব অ্যাপ বন্ধ। সময় শেষের আগে খোলা যাবে না।" })
        val row = LinearLayout(this); box.addView(row)
        for ((l, m) in listOf("১ ঘণ্টা" to 60, "২ ঘণ্টা" to 120, "৫ ঘণ্টা" to 300, "২৪ ঘণ্টা" to 1440))
            row.addView(btn(l) { confirm("$l শাটডাউন শুরু হবে। মাঝপথে বন্ধ করা যাবে না। নিশ্চিত?") {
                Store.lock(this, "shutdown", Store.now() + m * 60000L); vpn() } }, LinearLayout.LayoutParams(0, -2, 1f))

        box.addView(title("৩. ১৮+ কনটেন্ট অটো ব্লক"))
        box.addView(btn("১০ বছরের জন্য চালু করুন (আর বন্ধ করা যাবে না)") { confirm("এটা ১০ বছর বন্ধ করা যাবে না, Settings-ও খোলা যাবে না। নিশ্চিত?") { Store.lock(this, "adult", Store.now() + 3650 * DAY); vpn() } })

        box.addView(title("৪. সাইট ও অ্যাপ লক"))
        val days = Spinner(this); val opts = listOf(1, 3, 7, 30)
        days.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, opts.map { "$it দিন" }); box.addView(days)
        for (n in Store.SOCIAL.keys) CheckBox(this).apply { text = n; siteBoxes.add(this); box.addView(this) }
        val other = EditText(this).apply { hint = "অন্য সাইট, যেমন example.com" }; box.addView(other)
        box.addView(TextView(this).apply { text = "অ্যাপ বাছুন:"; setPadding(0, dp(10), 0, 0) })
        val pm = packageManager
        pm.getInstalledApplications(0).filter { pm.getLaunchIntentForPackage(it.packageName) != null && it.packageName != packageName }
            .sortedBy { pm.getApplicationLabel(it).toString().lowercase() }.forEach {
                val c = CheckBox(this).apply { text = pm.getApplicationLabel(it).toString() }; appBoxes.add(c to it.packageName); box.addView(c) }
        box.addView(btn("লক করুন") {
            val d = opts[days.selectedItemPosition]; val until = Store.now() + d * DAY
            val doms = siteBoxes.filter { it.isChecked }.flatMap { Store.SOCIAL[it.text.toString()]!!.split(" ") } +
                listOfNotNull(other.text.toString().trim().lowercase().removePrefix("https://").removePrefix("www.").substringBefore("/").ifEmpty { null })
            val apps = appBoxes.filter { it.first.isChecked }.map { it.second }
            if (doms.isEmpty() && apps.isEmpty()) return@btn
            confirm("$d দিন লক হবে। মেয়াদের আগে খোলা যাবে না। চালু করবেন?") {
                doms.forEach { Store.lock(this, "s:$it", until) }; apps.forEach { Store.lock(this, "a:$it", until) }
                (siteBoxes.map { it } + appBoxes.map { it.first }).forEach { it.isChecked = false }; vpn() }
        })
        box.addView(TextView(this).apply { text = "টিপ: ফোনের Settings > Private DNS বন্ধ রাখুন, আর Chrome-এর Secure DNS বন্ধ করুন।"; setPadding(0, dp(14), 0, 0) })
    }

    private fun confirm(msg: String, ok: () -> Unit) = AlertDialog.Builder(this).setMessage(msg)
        .setPositiveButton("হ্যাঁ") { _, _ -> ok() }.setNegativeButton("না", null).show()

    private fun vpn() {
        val i = VpnService.prepare(this)
        if (i != null) startActivityForResult(i, 1) else startService(Intent(this, DnsVpn::class.java))
    }
    override fun onActivityResult(r: Int, c: Int, d: Intent?) { if (r == 1 && c == RESULT_OK) startService(Intent(this, DnsVpn::class.java)) }

    private val tick = object : Runnable { override fun run() { refresh(); h.postDelayed(this, 1000) } }
    override fun onResume() { super.onResume(); if (Store.adult(this)) Store.lock(this, "adult", Store.now() + 3650 * DAY); tick.run() }
    override fun onPause() { h.removeCallbacks(tick) }

    private fun fmt(ms: Long): String { val s = ms / 1000; return if (s >= 86400) "${s / 86400} দিন" else "%02d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) }
    private fun refresh() {
        val sb = StringBuilder()
        if (Store.shutdown(this)) sb.append("🔒 শাটডাউন চলছে: ${fmt(Store.until(this, "shutdown") - Store.now())} বাকি\n")
        if (Store.adult(this)) sb.append("✅ ১৮+ ব্লক চালু\n")
        Store.active(this, "s:").forEach { sb.append("🌐 ${it.key}: ${fmt(it.value - Store.now())}\n") }
        Store.active(this, "a:").forEach { sb.append("📵 ${it.key}: ${fmt(it.value - Store.now())}\n") }
        status.text = sb.toString().ifEmpty { "এখন কোনো লক নেই।" }
    }
}
