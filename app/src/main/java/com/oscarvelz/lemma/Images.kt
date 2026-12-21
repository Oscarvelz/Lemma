package com.oscarvelz.lemma

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Image shortcuts: the picture itself lives in the app's private storage
 * (files/images/), and the phrase record holds only its file name. The
 * image reaches other apps through the clipboard as a content Uri served
 * by the app's FileProvider: the only road Android gives an app to put a
 * picture into another app's field.
 */
object Images {

    fun dir(ctx: Context): File {
        val d = File(ctx.filesDir, "images")
        if (!d.exists()) d.mkdirs()
        return d
    }

    fun file(ctx: Context, name: String): File = File(dir(ctx), name)

    fun exists(ctx: Context, name: String): Boolean = name.isNotEmpty() && file(ctx, name).exists()

    /** Copy the picked image into private storage; returns its file name. */
    fun store(ctx: Context, uri: Uri): String? {
        return try {
            val ext = extensionFor(ctx, uri)
            val name = UUID.randomUUID().toString() + ext
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(file(ctx, name)).use { out -> input.copyTo(out) }
            } ?: return null
            name
        } catch (_: Exception) {
            null
        }
    }

    /** Keep bytes that arrived inside a file (a backup): returns the name. */
    fun storeBytes(ctx: Context, bytes: ByteArray, ext: String): String? {
        return try {
            val name = UUID.randomUUID().toString() + ext
            FileOutputStream(file(ctx, name)).use { it.write(bytes) }
            name
        } catch (_: Exception) {
            null
        }
    }

    fun read(ctx: Context, name: String): ByteArray? {
        return try {
            val f = file(ctx, name)
            if (f.exists()) f.readBytes() else null
        } catch (_: Exception) {
            null
        }
    }

    fun delete(ctx: Context, name: String) {
        try {
            if (name.isNotEmpty()) file(ctx, name).delete()
        } catch (_: Exception) {}
    }

    /** The content Uri other apps read the image through, with the grant. */
    fun uriFor(ctx: Context, name: String): Uri =
        androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file(ctx, name))

    private fun extensionFor(ctx: Context, uri: Uri): String {
        val mime = try { ctx.contentResolver.getType(uri) } catch (_: Exception) { null }
        return when (mime) {
            "image/png" -> ".png"
            "image/webp" -> ".webp"
            "image/gif" -> ".gif"
            else -> ".jpg"
        }
    }
}
