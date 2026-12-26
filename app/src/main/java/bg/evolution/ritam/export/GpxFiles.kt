package bg.evolution.ritam.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import bg.evolution.ritam.data.WorkoutDetail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import bg.evolution.ritam.core.tr

/** Hands a workout's GPX to other apps (share sheet) or writes it where the user chose. */
object GpxFiles {
    private fun build(d: WorkoutDetail) = Gpx.build(d.workout, d.route, d.heartRate, d.ride)

    /** A share-sheet intent with the GPX file attached. */
    suspend fun shareIntent(context: Context, d: WorkoutDetail): Intent = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val name = Gpx.fileName(d.workout)
        val file = File(dir, name)
        file.writeText(build(d))
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType(Gpx.MIME)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, name)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(name, uri)
        Intent.createChooser(send, tr("Сподели маршрута", "Share the route"))
    }

    /** Writes the GPX to a document the user picked. */
    suspend fun save(context: Context, uri: Uri, d: WorkoutDetail): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(build(d).toByteArray()) } != null
        }.getOrDefault(false)
    }
}
