package bg.evolution.ritam.voice.piper

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.RandomAccessFile

/** The 63 MB model stays out of the phone's backup, also when 1.5.0 put it in the backed-up files. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DimitarModelTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val name = "bg_BG-dimitar-medium.onnx"

    private fun oldFile(size: Long) = File(File(context.filesDir, "voices").apply { mkdirs() }, name).also {
        RandomAccessFile(it, "rw").use { f -> f.setLength(size) }
    }

    private fun model() = DimitarModel(context, CoroutineScope(Dispatchers.Unconfined))

    @Test fun aModelFrom150IsMovedOutOfTheBackup() {
        oldFile(DimitarModel.SIZE)
        assertEquals(DimitarModel.State.Ready, model().state.value)
        assertTrue(File(File(context.noBackupFilesDir, "voices"), name).length() == DimitarModel.SIZE)
        assertFalse(File(context.filesDir, "voices").exists())
    }

    @Test fun aBrokenOldModelIsDropped() {
        oldFile(1234)
        assertEquals(DimitarModel.State.Missing, model().state.value)
        assertFalse(File(context.filesDir, "voices").exists())
    }

    @Test fun nothingThereMeansMissing() {
        assertEquals(DimitarModel.State.Missing, model().state.value)
    }
}
