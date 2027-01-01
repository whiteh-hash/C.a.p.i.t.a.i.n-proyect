package com.example

import com.example.apps.ScreenNode
import com.example.apps.ScreenSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenSnapshotTest {

    private fun node(
        text: String = "",
        desc: String = "",
        clickable: Boolean = false,
        editable: Boolean = false,
        password: Boolean = false
    ) = ScreenNode(1, "android.widget.TextView", "id/x", text, desc, clickable, editable, password, "0,0,1,1")

    @Test
    fun passwordValues_neverLeaveTheDevice() {
        val snap = ScreenSnapshot.render("com.example.chat", listOf(node(text = "s3cr3t-pass", editable = true, password = true)))
        val element = snap.getJSONArray("elements").getJSONObject(0)
        assertEquals("[campo protegido]", element.getString("text"))
        assertFalse(element.getBoolean("editable"))
        assertEquals(1, snap.getInt("protected_fields"))
        assertFalse(snap.toString().contains("s3cr3t-pass"))
    }

    @Test
    fun emptyNodes_areSkipped() {
        val snap = ScreenSnapshot.render("p", listOf(node(), node(text = "Hola")))
        assertEquals(1, snap.getJSONArray("elements").length())
    }

    @Test
    fun nodeCount_isCapped_andFlagged() {
        val nodes = (1..(ScreenSnapshot.MAX_NODES + 50)).map { node(text = "item $it") }
        val snap = ScreenSnapshot.render("p", nodes)
        assertEquals(ScreenSnapshot.MAX_NODES, snap.getJSONArray("elements").length())
        assertTrue(snap.getBoolean("truncated"))
    }

    @Test
    fun longText_isTruncated() {
        val snap = ScreenSnapshot.render("p", listOf(node(text = "x".repeat(2_000))))
        val text = snap.getJSONArray("elements").getJSONObject(0).getString("text")
        assertEquals(ScreenSnapshot.MAX_TEXT, text.length)
    }
}
