package com.example.apps

import org.json.JSONArray
import org.json.JSONObject

/** One accessibility node, already copied out of the Android object (recyclable). */
data class ScreenNode(
    val depth: Int,
    val className: String,
    val viewId: String,
    val text: String,
    val description: String,
    val clickable: Boolean,
    val editable: Boolean,
    val password: Boolean,
    val bounds: String
)

/** Turns raw nodes into the compact JSON the model receives. Passwords never leave the device. */
object ScreenSnapshot {
    const val MAX_NODES = 200
    const val MAX_TEXT = 300

    fun render(packageName: String, nodes: List<ScreenNode>): JSONObject {
        val items = JSONArray()
        var truncated = false
        var protectedFields = 0
        for (node in nodes) {
            if (node.password) protectedFields++
            val hasContent = node.text.isNotBlank() || node.description.isNotBlank() ||
                node.clickable || node.editable || node.password
            if (!hasContent) continue
            if (items.length() >= MAX_NODES) {
                truncated = true
                break
            }
            items.put(
                JSONObject()
                    .put("depth", node.depth)
                    .put("class", node.className.substringAfterLast('.'))
                    .put("id", node.viewId)
                    .put("text", if (node.password) "[campo protegido]" else node.text.take(MAX_TEXT))
                    .put("desc", node.description.take(MAX_TEXT))
                    .put("clickable", node.clickable)
                    .put("editable", node.editable && !node.password)
                    .put("bounds", node.bounds)
            )
        }
        return JSONObject()
            .put("package", packageName)
            .put("elements", items)
            .put("truncated", truncated)
            .put("protected_fields", protectedFields)
    }
}
