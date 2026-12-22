package app.gblab.data

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Downloads and caches OpenStreetMap tiles. Only used when the user switched maps on in the Data page. */
object Tiles {
    private const val UA = "GadgetbridgeLab/0.1 (personal health dashboard, open source)"
    private const val MAX_AGE_MS = 14L * 24 * 3600 * 1000      // the tile usage policy asks for caching of at least a week

    fun get(ctx: Context, z: Int, x: Int, y: Int): ImageBitmap? {
        val n = 1 shl z
        if (y !in 0 until n) return null
        val xx = Math.floorMod(x, n)
        val f = File(ctx.cacheDir, "tiles/$z/$xx/$y.png")
        if (f.exists() && f.length() > 0 && System.currentTimeMillis() - f.lastModified() < MAX_AGE_MS) {
            BitmapFactory.decodeFile(f.path)?.let { return it.asImageBitmap() }
        }
        return try {
            val c = URL("https://tile.openstreetmap.org/$z/$xx/$y.png").openConnection() as HttpURLConnection
            c.setRequestProperty("User-Agent", UA); c.connectTimeout = 8000; c.readTimeout = 8000
            if (c.responseCode != 200) return stale(f)
            f.parentFile?.mkdirs()
            c.inputStream.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
            BitmapFactory.decodeFile(f.path)?.asImageBitmap()
        } catch (e: Exception) {
            stale(f)
        }
    }

    /** An old cached tile is better than none when offline. */
    private fun stale(f: File): ImageBitmap? = if (f.exists() && f.length() > 0) BitmapFactory.decodeFile(f.path)?.asImageBitmap() else null

    fun clear(ctx: Context) { File(ctx.cacheDir, "tiles").deleteRecursively() }
}
