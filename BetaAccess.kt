package uz.beta.app

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

class BetaAccess : AccessibilityService() {
    companion object { var instance: BetaAccess? = null }
    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onUnbind(intent: android.content.Intent?): Boolean { instance = null; return super.onUnbind(intent) }
}
