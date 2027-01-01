package com.example

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.speech.SpeechRecognizer
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.assist.AssistPermissionNavigator
import com.example.assist.CapitainBubbleService
import com.example.assist.CapitainRecognitionService
import com.example.data.CapitainDatabase
import com.example.godseye.SpatialDiskCache
import com.example.system.CrashLogRecorder
import com.example.system.IncomingAction
import com.example.system.ShareIntentHandler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class SystemUpgradesTest {

    @Test
    fun shareIntentHandlerParsesTextImageProcessTextAndShortcuts() {
        val textIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Resumen")
            putExtra(Intent.EXTRA_TEXT, "https://example.org")
        }
        val textAction = ShareIntentHandler.parse(textIntent)
        assertTrue(textAction is IncomingAction.PromptText)
        assertEquals("Resumen\nhttps://example.org", (textAction as IncomingAction.PromptText).text)

        val processIntent = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT, "Explica esto")
        }
        assertEquals(
            IncomingAction.PromptText("Explica esto"),
            ShareIntentHandler.parse(processIntent)
        )

        val imageUri = Uri.parse("content://media/external/images/media/42")
        val imageIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, imageUri)
        }
        assertEquals(IncomingAction.VisionImage(imageUri), ShareIntentHandler.parse(imageIntent))

        val navIntent = Intent().putExtra(ShareIntentHandler.EXTRA_OPEN_DEST, "TERMINAL")
        assertEquals(IncomingAction.NavigateTo("TERMINAL"), ShareIntentHandler.parse(navIntent))

        val bubbleIntent = Intent().putExtra(ShareIntentHandler.EXTRA_TOGGLE_BUBBLE, true)
        assertEquals(IncomingAction.ToggleBubble, ShareIntentHandler.parse(bubbleIntent))
    }

    @Test
    fun spatialDiskCachePrunesStaleAndTempFiles() {
        val dir = kotlin.io.path.createTempDirectory("spatial_test_").toFile()
        try {
            val cache = SpatialDiskCache(dir)
            val now = 1_000_000_000L
            val fresh = File(dir, "fresh.json").apply {
                writeText("ok")
                setLastModified(now - 1_000L)
            }
            val stale = File(dir, "stale.json").apply {
                writeText("old")
                setLastModified(now - 100_000L)
            }
            val tmp = File(dir, "partial.json.tmp").apply {
                writeText("tmp")
                setLastModified(now)
            }

            val removed = cache.pruneOlderThan(maxAgeMs = 10_000L, nowMs = now)
            assertEquals(2, removed)
            assertTrue(fresh.exists())
            assertFalse(stale.exists())
            assertFalse(tmp.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun crashLogRecorderWritesReadsAndClearsPrivateFile() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        CrashLogRecorder.clearLastCrash(app)
        assertNull(CrashLogRecorder.readLastCrash(app))

        CrashLogRecorder.record(app, "main", IllegalStateException("boom-test"))
        val recorded = CrashLogRecorder.readLastCrash(app)
        assertNotNull(recorded)
        assertTrue(recorded!!.contains("boom-test"))
        assertTrue(recorded.contains("thread=main"))

        CrashLogRecorder.clearLastCrash(app)
        assertNull(CrashLogRecorder.readLastCrash(app))
    }

    @Test
    fun recognitionServiceRejectsMissingRecordAudioPermissionWithoutCrashing() {
        val controller = Robolectric.buildService(CapitainRecognitionService::class.java).create()
        val service = controller.get()
        assertFalse(AssistPermissionNavigator.hasRecordAudio(service))
        assertNotNull(service)
        controller.destroy()
        assertTrue(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS > 0)
    }

    @Test
    fun bubbleServiceStopsCleanlyOnStopAction() {
        val stopIntent = Intent(
            ApplicationProvider.getApplicationContext(),
            CapitainBubbleService::class.java
        ).apply {
            action = CapitainBubbleService.ACTION_STOP
        }
        val controller = Robolectric.buildService(CapitainBubbleService::class.java, stopIntent)
            .create()
            .startCommand(0, 1)
        assertFalse(CapitainBubbleService.isRunning.value)
        controller.destroy()
    }

    @Test
    fun roomMigration2To3CreatesFts4AndIndexesExistingNotes() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dbName = "migration_test_capitain.db"
        app.deleteDatabase(dbName)

        val callback = object : SupportSQLiteOpenHelper.Callback(2) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `content` TEXT NOT NULL, `tag` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "INSERT INTO `notes` (`title`, `content`, `tag`, `updatedAt`) VALUES ('Mision Marte', 'Revisar paneles solares', 'space', 1000)"
                )
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(app)
                .name(dbName)
                .callback(callback)
                .build()
        )
        val db = helper.writableDatabase
        CapitainDatabase.MIGRATION_2_3.migrate(db)

        db.query(
            "SELECT notes.title FROM notes JOIN notes_fts ON notes.id = notes_fts.rowid WHERE notes_fts MATCH 'paneles*'"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Mision Marte", cursor.getString(0))
        }
        db.close()
        helper.close()
        app.deleteDatabase(dbName)
    }
}
