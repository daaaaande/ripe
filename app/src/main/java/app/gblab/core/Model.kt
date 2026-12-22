package app.gblab.core

/** One database row: column alias -> value (Long, Double, String or null). */
typealias Row = Map<String, Any?>

/** Runs [sql] when [table] exists in the database, otherwise returns no rows (R: q). */
typealias Query = (table: String, sql: String) -> List<Row>

fun Row.dbl(k: String): Double = (this[k] as? Number)?.toDouble() ?: Double.NaN
fun Row.int(k: String): Int = (this[k] as? Number)?.toLong()?.toInt() ?: NA_I
fun Row.lng(k: String): Long = (this[k] as? Number)?.toLong() ?: Long.MIN_VALUE
fun Row.firstDbl(vararg keys: String): Double {
    for (k in keys) if (containsKey(k)) return dbl(k)
    return Double.NaN
}

/** Common minute / sleep row shape shared by all device brands (src 11 = minute, 13 = staged sleep, 10 = unstaged sleep). */
data class ActRow(
    val ts: Long, val ots: Long, val src: Int, val kind: Int, val steps: Int,
    val cal: Int, val dist: Int, val spo: Int, val hr: Int, val rhr: Int,
)

data class StressRow(val ts: Double, val stress: Double, val level: Int)

/** Everything one database (or the merge of several) provides, in a brand independent shape. */
data class Parts(
    val act: List<ActRow> = emptyList(),
    val stress: List<StressRow> = emptyList(),
    val wk: List<Row> = emptyList(),
    val wd: List<Row> = emptyList(),
    val pace: List<Row> = emptyList(),
    val base: List<Row> = emptyList(),
    val user: Row? = null,
    val goal: Row? = null,
    val device: List<Row> = emptyList(),
    val hrv: List<Row> = emptyList(),
    val temp: List<Row> = emptyList(),
    val sstage: List<Row> = emptyList(),
    val sstat: List<Row> = emptyList(),
    val apnea: List<Row> = emptyList(),
    val ecg: List<Row> = emptyList(),
    val ecgd: List<Row> = emptyList(),
    val emo: List<Row> = emptyList(),
    val batt: List<Row> = emptyList(),
    val family: String = "",
)

/** R: SPORT (Huawei workout kinds). */
val SPORT = mapOf(
    16 to "Running", 32 to "Walking", 64 to "Swimming", 128 to "Cycling", 256 to "Treadmill",
    512 to "Exercise (generic)", 1024 to "Open-water swim", 2048 to "Indoor cycling", 1048576 to "Badminton",
)

fun sportLabel(kind: Int?): String = when {
    kind == null || kind == NA_I -> "Workout"
    else -> SPORT[kind] ?: "Kind $kind"
}
