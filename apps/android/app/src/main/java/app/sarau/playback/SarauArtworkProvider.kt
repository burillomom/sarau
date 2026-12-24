package app.sarau.playback

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.annotation.DrawableRes
import app.sarau.SarauApplication
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest

/**
 * Read-only local ContentProvider that proxies and disk-caches album artwork
 * from the Sarau Hub so Android Auto, lock screen, and system media surfaces
 * render covers cleanly even over LAN HTTP or Bearer-authenticated Hubs.
 */
class SarauArtworkProvider : ContentProvider() {
    companion object {
        const val AUTHORITY = "app.sarau.artwork"
        private const val CACHE_DIR_NAME = "auto_art"
        private const val MAX_CACHE_FILES = 160

        fun uriFor(coverId: String?, size: Int = 400): Uri? {
            val clean = coverId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val clamped = size.coerceIn(128, 800)
            return Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath(clean)
                .appendQueryParameter("size", clamped.toString())
                .build()
        }

        fun drawableUri(packageName: String, @DrawableRes resId: Int): Uri =
            Uri.parse("android.resource://$packageName/$resId")

        private fun sha256Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            val out = CharArray(digest.size * 2)
            val hex = "0123456789abcdef"
            for (i in digest.indices) {
                val v = digest[i].toInt() and 0xFF
                out[i * 2] = hex[v ushr 4]
                out[i * 2 + 1] = hex[v and 0x0F]
            }
            return String(out)
        }
    }

    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") {
            throw SecurityException("SarauArtworkProvider is read-only")
        }
        val coverId = uri.lastPathSegment?.takeIf { it.isNotBlank() }
            ?: throw FileNotFoundException("Missing cover ID")
        val size = uri.getQueryParameter("size")?.toIntOrNull()?.coerceIn(128, 800) ?: 400

        val appContext = context?.applicationContext
            ?: throw FileNotFoundException("Context unavailable")
        val container = (appContext as? SarauApplication)?.container
        container?.offlineStore?.localCoverFile(coverId)?.let { localCover ->
            return ParcelFileDescriptor.open(localCover, ParcelFileDescriptor.MODE_READ_ONLY)
        }
        val dir = File(appContext.cacheDir, CACHE_DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }

        val key = sha256Hex("$coverId|$size")
        val target = File(dir, "$key.img")

        if (!target.exists() || target.length() == 0L) {
            if (container == null) {
                throw FileNotFoundException("Sarau container unavailable")
            }
            val bytes = container.api.fetchCoverBytes(container.config.value, coverId, size)
                ?.takeIf { it.isNotEmpty() }
                ?: throw FileNotFoundException("Cover not available")
            val tmp = File(dir, "$key.tmp.${Thread.currentThread().id}")
            try {
                tmp.writeBytes(bytes)
                if (!tmp.renameTo(target)) {
                    target.writeBytes(bytes)
                    tmp.delete()
                }
            } finally {
                if (tmp.exists()) tmp.delete()
            }
            pruneCacheIfNeeded(dir)
        } else {
            target.setLastModified(System.currentTimeMillis())
        }

        return ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun pruneCacheIfNeeded(dir: File) {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".img") } ?: return
        if (files.size <= MAX_CACHE_FILES) return
        files.sortedBy { it.lastModified() }
            .take(files.size - MAX_CACHE_FILES)
            .forEach { it.delete() }
    }

    override fun getType(uri: Uri): String = "image/jpeg"

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor = MatrixCursor(projection ?: emptyArray(), 0)

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0
}
