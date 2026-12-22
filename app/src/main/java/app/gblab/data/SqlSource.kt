package app.gblab.data

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import app.gblab.core.Parts
import app.gblab.core.Query
import app.gblab.core.Row
import app.gblab.core.adaptHuami
import app.gblab.core.adaptHuawei
import java.io.Closeable
import java.io.File

/** Read-only view of one Gadgetbridge database file (R: DBI + RSQLite). */
class SqlSource(file: File) : Closeable {
    private val db: SQLiteDatabase = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
    private val tables: Set<String> = buildSet {
        db.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c -> while (c.moveToNext()) add(c.getString(0)) }
    }

    fun count(table: String): Long =
        if (table !in tables) 0L else db.rawQuery("SELECT COUNT(*) FROM \"$table\"", null).use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }

    /** R: q(). Returns no rows when the table does not exist (older or other-brand databases). */
    val query: Query = { table, sql ->
        if (table !in tables) emptyList() else try { exec(sql) } catch (e: Exception) { emptyList() }
    }

    private fun exec(sql: String): List<Row> {
        val out = ArrayList<Row>()
        db.rawQuery(sql, null).use { c ->
            val names = c.columnNames
            while (c.moveToNext()) {
                val row = HashMap<String, Any?>(names.size * 2)
                for (i in names.indices) {
                    row[names[i]] = when (c.getType(i)) {
                        Cursor.FIELD_TYPE_INTEGER -> c.getLong(i)
                        Cursor.FIELD_TYPE_FLOAT -> c.getDouble(i)
                        Cursor.FIELD_TYPE_STRING -> c.getString(i)
                        else -> null              // NULL and BLOB (samples blobs are not needed)
                    }
                }
                out.add(row)
            }
        }
        return out
    }

    /** First and last activity timestamp (seconds) in this database, or null when it has no activity table. */
    fun range(): Pair<Long, Long>? {
        var lo = Long.MAX_VALUE; var hi = Long.MIN_VALUE
        for (t in listOf("HUAWEI_ACTIVITY_SAMPLE", "MI_BAND_ACTIVITY_SAMPLE", "HUAMI_EXTENDED_ACTIVITY_SAMPLE")) {
            if (t !in tables) continue
            db.rawQuery("SELECT MIN(TIMESTAMP), MAX(TIMESTAMP) FROM $t", null).use { c ->
                if (c.moveToFirst() && !c.isNull(0)) { lo = minOf(lo, c.getLong(0)); hi = maxOf(hi, c.getLong(1)) }
            }
        }
        return if (lo <= hi) lo to hi else null
    }

    /** R: detection by which brand tables hold data. */
    fun readParts(): Parts {
        val huawei = count("HUAWEI_ACTIVITY_SAMPLE")
        val huami = count("MI_BAND_ACTIVITY_SAMPLE") + count("HUAMI_EXTENDED_ACTIVITY_SAMPLE")
        return when {
            huawei > 0 && huawei >= huami -> adaptHuawei(query)
            huami > 0 -> adaptHuami(query)
            else -> Parts()
        }
    }

    override fun close() = db.close()
}
