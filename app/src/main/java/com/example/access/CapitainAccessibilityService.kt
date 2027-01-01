package com.example.access

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.apps.ScreenNode

/**
 * Accessibility service used ONLY for the "Apps del Capitán" layer.
 * It reads the active window and performs single actions. It never reads in the background:
 * the tools ask for a snapshot or an action, and the policy in AppAccessPolicy decides whether it runs.
 */
class CapitainAccessibilityService : AccessibilityService() {

    companion object {
        /** Non-null while Android has bound the service. */
        @Volatile
        var connected: CapitainAccessibilityService? = null
            private set

        /** Package of the last window that came to the foreground (from window-state events). */
        @Volatile
        var foregroundPackage: String = ""
            private set
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        connected = this
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        connected = null
        foregroundPackage = ""
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        connected = null
        super.onDestroy()
    }

    override fun onInterrupt() = Unit

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString().orEmpty()
            if (pkg.isNotBlank()) foregroundPackage = pkg
        }
    }

    /** Package that owns the active window right now, or empty if unknown. */
    fun activeWindowPackage(): String = rootInActiveWindow?.packageName?.toString().orEmpty()

    /** Flat, depth-first copy of the active window, capped at [maxNodes]. */
    fun readActiveWindow(maxNodes: Int = 400): List<ScreenNode> {
        val root = rootInActiveWindow ?: return emptyList()
        val out = ArrayList<ScreenNode>()
        collect(root, 0, out, maxNodes)
        return out
    }

    private fun collect(node: AccessibilityNodeInfo, depth: Int, out: MutableList<ScreenNode>, max: Int) {
        if (out.size >= max) return
        val rect = Rect()
        node.getBoundsInScreen(rect)
        out += ScreenNode(
            depth = depth,
            className = node.className?.toString().orEmpty(),
            viewId = node.viewIdResourceName.orEmpty(),
            text = node.text?.toString().orEmpty(),
            description = node.contentDescription?.toString().orEmpty(),
            clickable = node.isClickable,
            editable = node.looksEditable(),
            password = node.isPassword,
            bounds = "${rect.left},${rect.top},${rect.right},${rect.bottom}"
        )
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collect(child, depth + 1, out, max)
            if (out.size >= max) break
        }
    }

    /** Clicks the first element whose text or description contains [label]. Returns false if none or not clickable. */
    fun clickByLabel(label: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val needle = label.trim().lowercase()
        if (needle.isEmpty()) return false
        val match = findByLabel(root, needle) ?: return false
        var node: AccessibilityNodeInfo? = match
        var hops = 0
        while (node != null && hops < 5) {
            if (node.isClickable) return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            node = node.parent
            hops++
        }
        return false
    }

    /** Writes text into the first editable, non-password field of the active window. */
    fun typeIntoFirstEditable(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val field = findEditable(root) ?: return false
        field.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    fun scroll(forward: Boolean): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = findScrollable(root) ?: return false
        val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        return target.performAction(action)
    }

    fun goBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    private fun findByLabel(node: AccessibilityNodeInfo, needle: String): AccessibilityNodeInfo? {
        val text = node.text?.toString().orEmpty().lowercase()
        val desc = node.contentDescription?.toString().orEmpty().lowercase()
        if (!node.isPassword && (text.contains(needle) || desc.contains(needle))) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findByLabel(child, needle)
            if (found != null) return found
        }
        return null
    }

    private fun findEditable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.looksEditable() && !node.isPassword) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findEditable(child)
            if (found != null) return found
        }
        return null
    }

    private fun findScrollable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isScrollable) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findScrollable(child)
            if (found != null) return found
        }
        return null
    }

    private fun AccessibilityNodeInfo.looksEditable(): Boolean =
        (Build.VERSION.SDK_INT >= 28 && isEditable) || className?.contains("EditText") == true
}
