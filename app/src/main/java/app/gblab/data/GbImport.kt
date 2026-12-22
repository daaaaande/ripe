package app.gblab.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.File
import java.io.InputStream
import java.util.zip.CRC32
import java.util.zip.ZipInputStream

/**
 * Copies Gadgetbridge exports into app storage. Anything the user picks (files or a whole folder) is sniffed by content:
 * zip archives are opened, SQLite databases and .fit workout files are kept, everything else is ignored.
 * Importing is additive; the same file picked twice is stored once.
 */
object GbImport {
    private const val SQLITE_MAGIC = "SQLite format 3"

    fun dbDir(ctx: Context) = File(ctx.filesDir, "data/db").apply { mkdirs() }
    fun fitDir(ctx: Context) = File(ctx.filesDir, "data/fit").apply { mkdirs() }

    private fun head(f: File, n: Int): ByteArray = f.inputStream().use { s -> ByteArray(n).also { s.read(it) } }
    private fun isSqlite(f: File) = f.length() > 100 && String(head(f, 15), Charsets.ISO_8859_1) == SQLITE_MAGIC
    private fun isZip(f: File) = f.length() > 4 && head(f, 2).let { it[0] == 'P'.code.toByte() && it[1] == 'K'.code.toByte() }
    private fun isFit(f: File) = f.length() > 14 && String(head(f, 12), Charsets.ISO_8859_1).substring(8, 12) == ".FIT"

    private fun sanitize(s: String) = s.replace(Regex("[^A-Za-z0-9.-]"), "_").take(60)
    fun dbLabel(f: File): String = f.name.substringAfter("__").removeSuffix(".db")

    /** A short content fingerprint (size + CRC of the first 256 KB), so re-picking the same file does not store it twice. */
    private fun fingerprint(f: File): String {
        val crc = CRC32(); val buf = ByteArray(65536); var left = 262144
        f.inputStream().use { s -> while (left > 0) { val n = s.read(buf, 0, minOf(buf.size, left)); if (n <= 0) break; crc.update(buf, 0, n); left -= n } }
        return "${f.length()}_${java.lang.Long.toHexString(crc.value)}"
    }

    class Counter { var db = 0; var fit = 0 }

    private fun absorb(ctx: Context, f: File, label: String, c: Counter) {
        when {
            isZip(f) -> ZipInputStream(f.inputStream()).use { zis ->
                var e = zis.nextEntry
                while (e != null) {
                    if (!e.isDirectory) {
                        val part = File.createTempFile("entry", ".tmp", ctx.cacheDir)
                        part.outputStream().use { zis.copyTo(it) }
                        absorb(ctx, part, e.name.substringAfterLast('/'), c); part.delete()
                    }
                    e = zis.nextEntry
                }
            }
            isSqlite(f) -> {
                val dest = File(dbDir(ctx), fingerprint(f) + "__" + sanitize(label) + ".db")
                if (!dest.exists()) { f.copyTo(dest); c.db++ }
            }
            isFit(f) -> {
                val dest = File(fitDir(ctx), fingerprint(f) + "_" + sanitize(label))
                if (!dest.exists()) { f.copyTo(dest); c.fit++ }
            }
        }
    }

    fun summary(c: Counter) = "${c.db} new database(s), ${c.fit} new workout file(s)"

    private fun displayName(ctx: Context, uri: Uri): String =
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "watch"

    private fun copyUri(ctx: Context, uri: Uri): File? {
        val tmp = File.createTempFile("import", ".tmp", ctx.cacheDir)
        val ok = ctx.contentResolver.openInputStream(uri)?.use { copy(it, tmp); true } ?: false
        return if (ok) tmp else { tmp.delete(); null }
    }

    /** One or several picked files (database, zip or .fit). */
    fun importFiles(ctx: Context, uris: List<Uri>): Counter {
        val c = Counter()
        for (u in uris) { val t = copyUri(ctx, u) ?: continue; try { absorb(ctx, t, displayName(ctx, u), c) } finally { t.delete() } }
        return c
    }

    /** Everything useful below a picked folder: databases, zips of databases and .fit files, subfolders included. */
    fun importFolder(ctx: Context, tree: Uri, seen: MutableSet<String>): Counter {
        val c = Counter()
        fun walk(docId: String) {
            val kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
            val rows = ArrayList<Array<Any?>>()
            ctx.contentResolver.query(kids, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED), null, null, null)?.use { cur ->
                while (cur.moveToNext()) rows.add(arrayOf(cur.getString(0), cur.getString(1), cur.getString(2), cur.getLong(3), cur.getLong(4)))
            }
            for (r in rows) {
                val id = r[0] as String; val name = (r[1] as String?) ?: ""; val mime = r[2] as String?
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) { walk(id); continue }
                val ext = name.substringAfterLast('.', "").lowercase()
                if (ext !in setOf("", "db", "sqlite", "sqlite3", "zip", "fit")) continue
                // a file seen before (same id, size and modification time) is not copied again: hourly exports stay cheap
                val key = "$id|${r[3]}|${r[4]}"
                if (key in seen) continue
                val t = copyUri(ctx, DocumentsContract.buildDocumentUriUsingTree(tree, id)) ?: continue
                try { absorb(ctx, t, name, c); seen.add(key) } finally { t.delete() }
            }
        }
        walk(DocumentsContract.getTreeDocumentId(tree))
        return c
    }

    fun clearFits(ctx: Context) { fitDir(ctx).listFiles()?.forEach { it.delete() } }
    fun removeDb(ctx: Context, fileName: String) { File(dbDir(ctx), fileName).delete() }

    private fun copy(input: InputStream, to: File) { to.outputStream().use { input.copyTo(it) } }

    fun dbFiles(ctx: Context): List<File> = dbDir(ctx).listFiles()?.toList() ?: emptyList()
    fun fitFiles(ctx: Context): List<File> = fitDir(ctx).listFiles()?.toList() ?: emptyList()
}
