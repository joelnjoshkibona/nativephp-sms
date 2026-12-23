package com.blutrixx.plugins.nativephp_sms

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/**
 * Conversation wallpapers: a picture chosen in the phone's photo picker is shrunk (at most 1440 pixels on its long side,
 * JPEG) and kept in the app's own files (`wallpapers/<uuid>.jpg`), never in the gallery or a backup. The app keeps only
 * the file's name (threads.wallpaper, or its setting for every conversation) and asks for the picture as a data URL.
 */
object Wallpapers {
    private const val MAX_SIDE = 1440
    private val NAME = Regex("^[0-9a-f-]{36}\\.jpg$")

    class BadName : IllegalArgumentException("Not a wallpaper.")

    private fun dir(context: Context) = File(context.filesDir, "wallpapers").also { it.mkdirs() }

    private fun file(context: Context, name: String): File {
        if (!NAME.matches(name)) throw BadName()
        return File(dir(context), name)
    }

    /** Shrinks and keeps the picture; answers its name. */
    fun save(context: Context, uri: Uri): String {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val decoded = context.contentResolver.openInputStream(uri)!!.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw IllegalArgumentException("Not a picture.")
        val scale = MAX_SIDE.toFloat() / maxOf(decoded.width, decoded.height)
        val bitmap = if (scale < 1f) Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt(), (decoded.height * scale).toInt(), true) else decoded
        val name = "${UUID.randomUUID()}.jpg"
        file(context, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 82, it) }
        return name
    }

    /** The picture as a data URL, or null when it is gone. */
    fun read(context: Context, name: String): String? {
        val f = file(context, name)
        if (!f.exists()) return null
        return "data:image/jpeg;base64," + Base64.encodeToString(f.readBytes(), Base64.NO_WRAP)
    }

    fun delete(context: Context, name: String): Boolean = file(context, name).delete()
}
