package org.munassiq.app.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.munassiq.app.BuildConfig
import org.munassiq.app.R
import org.munassiq.app.data.Repository

object DeviceActions {
    private fun launch(context: Context, intent: Intent) {
        try { context.startActivity(intent) }
        catch (_: ActivityNotFoundException) { Toast.makeText(context, context.getString(R.string.no_handler), Toast.LENGTH_LONG).show() }
    }

    fun external(context: Context, uri: Uri, mime: String? = null) {
        val intent = Intent(Intent.ACTION_VIEW).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        if (mime == null) intent.data = uri else intent.setDataAndType(uri, mime)
        launch(context, intent)
    }

    fun share(context: Context, title: String, url: String) {
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "$title\n$url"), context.getString(R.string.share)))
    }

    fun copy(context: Context, text: String) {
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("", text))
        // Android 13 and later confirm a copy themselves.
        if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(context, context.getString(R.string.copied), Toast.LENGTH_SHORT).show()
    }

    /** Hands one date to the calendar app with its place, its meeting link and a link back to the event. */
    fun calendar(context: Context, row: JSONObject, payload: JSONObject = row.optJSONObject("payload") ?: JSONObject(), page: String? = null) {
        val start = row.instant("starts_at") ?: return
        val notes = listOfNotNull(payload.text("online_url").takeIf(String::isNotBlank), page?.let { BuildConfig.SERVER_ORIGIN + it })
        launch(context, Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, payload.text("title"))
            .putExtra(CalendarContract.Events.EVENT_LOCATION, placeText(context, payload))
            .putExtra(CalendarContract.Events.DESCRIPTION, notes.joinToString("\n"))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start.toEpochMilli())
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, (row.instant("ends_at") ?: start.plusSeconds(3600)).toEpochMilli()))
    }

    suspend fun download(context: Context, repo: Repository, path: String, name: String, mime: String) {
        val bytes = repo.api.download(path)
        withContext(Dispatchers.IO) {
            val directory = context.cacheDir.resolve("exports").apply { mkdirs() }
            // Callers choose fixed filenames/extensions, never server-supplied paths.
            directory.resolve(name).writeBytes(bytes)
        }
        external(context, FileProvider.getUriForFile(context, context.packageName + ".files", context.cacheDir.resolve("exports").resolve(name)), mime)
    }
}
