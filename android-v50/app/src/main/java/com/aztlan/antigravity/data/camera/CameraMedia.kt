package com.aztlan.antigravity.data.camera

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * v1.4.19: where the drone camera's photos and videos are saved.
 *  - Android 10+: the shared gallery, Pictures/ETHELREDAI and Movies/ETHELREDAI (no storage permission needed).
 *  - Older phones: the app's own Pictures / Movies folder.
 */
object CameraMedia {

    const val FOLDER = "ETHELREDAI"

    private fun stamp(): String = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    /** Saves one still. Returns a message for the pilot (starts with "Photo saved" on success, "Photo not saved" otherwise). */
    fun savePhoto(context: Context, bmp: Bitmap): String {
        val name = "ETHELREDAI_" + stamp() + ".jpg"
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/$FOLDER")
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                if (uri == null) {
                    "Photo not saved: the phone refused the gallery entry."
                } else {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
                    }
                    "Photo saved: Pictures/$FOLDER/$name"
                }
            } else {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
                if (dir == null) {
                    "Photo not saved: no storage available."
                } else {
                    File(dir, name).outputStream().use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 92, out) }
                    "Photo saved in the app's Pictures folder: $name"
                }
            }
        } catch (e: Exception) {
            "Photo not saved: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    /** One video file being written. [finish] publishes it (keep = true) or throws it away (keep = false). */
    class VideoTarget internal constructor(
        val name: String,
        val where: String,
        private val resolver: ContentResolver?,
        private val uri: Uri?,
        private val pfd: ParcelFileDescriptor?,
        private val file: File?
    ) {
        fun newMuxer(): MediaMuxer =
            if (pfd != null) MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            else MediaMuxer(file!!.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

        fun finish(keep: Boolean) {
            try { pfd?.close() } catch (_: Exception) {}
            if (uri != null && resolver != null) {
                try {
                    if (keep) {
                        val v = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                        resolver.update(uri, v, null, null)
                    } else {
                        resolver.delete(uri, null, null)
                    }
                } catch (_: Exception) {}
            } else if (!keep) {
                try { file?.delete() } catch (_: Exception) {}
            }
        }
    }

    /** Opens a new empty MP4 target. Returns null (with the reason in [lastError]) if the phone refuses. */
    fun openVideo(context: Context): VideoTarget? {
        lastError = ""
        val name = "ETHELREDAI_" + stamp() + ".mp4"
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, name)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/$FOLDER")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                val pfd = if (uri != null) resolver.openFileDescriptor(uri, "rw") else null
                if (uri == null || pfd == null) {
                    if (uri != null) try { resolver.delete(uri, null, null) } catch (_: Exception) {}
                    lastError = "the phone refused the gallery entry"
                    null
                } else {
                    VideoTarget(name, "Movies/$FOLDER/$name", resolver, uri, pfd, null)
                }
            } else {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)
                if (dir == null) {
                    lastError = "no storage available"
                    null
                } else {
                    val f = File(dir, name)
                    VideoTarget(name, "the app's Movies folder: $name", null, null, null, f)
                }
            }
        } catch (e: Exception) {
            lastError = e.message ?: e.javaClass.simpleName
            null
        }
    }

    @Volatile var lastError: String = ""
        private set
}
