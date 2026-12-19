package com.focusguard.mobile
import android.content.Context

object Store {
    private val ADULT = listOf("porn", "xxx", "xvideos", "xnxx", "xhamster", "redtube", "youporn", "hentai",
        "onlyfans", "brazzers", "nsfw", "nudes", "camgirl", "erotic", "fetish", "spankbang", "chaturbate")
    val SOCIAL = linkedMapOf("Facebook" to "facebook.com fb.com", "YouTube" to "youtube.com youtu.be", "Instagram" to "instagram.com",
        "TikTok" to "tiktok.com", "X (Twitter)" to "x.com twitter.com", "Telegram" to "telegram.org t.me", "Reddit" to "reddit.com",
        "Snapchat" to "snapchat.com", "Discord" to "discord.com", "WhatsApp Web" to "whatsapp.com")
    private fun p(c: Context) = c.getSharedPreferences("fg", 0)
    fun now() = System.currentTimeMillis()
    /** লক শুধু বাড়ে, কমে না */
    fun lock(c: Context, key: String, until: Long) {
        val old = p(c).getLong(key, 0)
        if (until > old) p(c).edit().putLong(key, until).apply()
    }
    fun until(c: Context, key: String) = p(c).getLong(key, 0)
    fun active(c: Context, prefix: String): Map<String, Long> =
        p(c).all.filter { it.key.startsWith(prefix) && (it.value as Long) > now() }.mapKeys { it.key.substring(prefix.length) }.mapValues { it.value as Long }
    fun shutdown(c: Context) = until(c, "shutdown") > now()
    fun adult(c: Context) = until(c, "adult") > now()
    fun anyLock(c: Context) = shutdown(c) || adult(c) || active(c, "a:").isNotEmpty() || active(c, "s:").isNotEmpty()
    fun siteBlocked(c: Context, host: String): Boolean {
        val h = host.lowercase().trimEnd('.')
        val sites = active(c, "s:").keys
        val parts = h.split(".")
        if ((0 until parts.size - 1).any { parts.drop(it).joinToString(".") in sites }) return true
        return adult(c) && ADULT.any { h.contains(it) }
    }
}
