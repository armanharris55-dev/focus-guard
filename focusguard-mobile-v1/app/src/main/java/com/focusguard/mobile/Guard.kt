package com.focusguard.mobile
import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

class Guard : AccessibilityService() {
    private val allowed by lazy { setOf("com.android.systemui", "com.android.dialer", "com.google.android.dialer", "com.samsung.android.dialer",
        "com.android.contacts", "com.google.android.contacts", "com.android.mms", "com.google.android.apps.messaging",
        "com.samsung.android.messaging", "com.google.android.deskclock", "com.android.deskclock", packageName) }
    private val protectedPkgs = setOf("com.android.settings", "com.google.android.packageinstaller",
        "com.android.packageinstaller", "com.samsung.android.packageinstaller")

    private fun launcher(): String? =
        packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        if (e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg == packageName || pkg == launcher()) return
        val locked = Store.active(this, "a:").containsKey(pkg)
        val shut = Store.shutdown(this) && pkg !in allowed
        val guardSelf = Store.anyLock(this) && pkg in protectedPkgs
        if (locked || shut || guardSelf) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            val end = maxOf(Store.until(this, "a:$pkg"), if (shut) Store.until(this, "shutdown") else 0)
            val mins = ((end - Store.now()) / 60000).coerceAtLeast(1)
            Toast.makeText(this, "এই অ্যাপ বন্ধ আছে। আরও $mins মিনিট পর খুলবে।", Toast.LENGTH_LONG).show()
        }
    }
    override fun onInterrupt() {}
}
