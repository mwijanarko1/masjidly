package com.mikhailspeaks.masjidly.features.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.util.UUID

object PrayerShareIntent {
    /** Writes the PNG to the app cache and returns a send intent that grants read access to it. */
    fun create(context: Context, bitmap: Bitmap): Intent {
        // One folder per share, so a later share never replaces an image a receiver still reads.
        val root = File(context.cacheDir, "share")
        val dayAgo = System.currentTimeMillis() - 86_400_000
        root.listFiles()?.filter { it.lastModified() < dayAgo }?.forEach { it.deleteRecursively() }
        val directory = File(root, UUID.randomUUID().toString()).apply { mkdirs() }
        val file = File(directory, "masjidly-prayer-times.png")
        file.outputStream().use { output ->
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) throw IOException("PNG encoding failed")
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.share", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(null, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
