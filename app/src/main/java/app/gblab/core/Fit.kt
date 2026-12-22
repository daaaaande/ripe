package app.gblab.core

import kotlin.math.pow

class FitRec(
    val t: Double, val hr: Double, val speed: Double, val alt: Double,
    val dist: Double, val cad: Double, val lat: Double, val lon: Double,
)

class FitResult(
    val start: Double, val name: String?, val sport: String, val dur: Double,
    val kcal: Double, val dist: Double, val te: Double, val rec: List<FitRec>,
)

private const val FIT_EPOCH = 631065600.0   // seconds between 1970-01-01 and 1989-12-31

/** R: read_fit. Minimal, dependency-free reader (record + first session message, little/big endian). */
fun readFit(b: ByteArray): FitResult? {
    if (b.size < 14) return null
    if (String(b, 8, 4, Charsets.ISO_8859_1) != ".FIT") return null

    fun rd(pos: Int, sz: Int, big: Boolean, signed: Boolean = false): Double {
        if (pos < 0 || pos + sz > b.size) return Double.NaN
        var v = 0.0
        for (i in 0 until sz) {
            val byte = (b[if (big) pos + i else pos + sz - 1 - i].toInt() and 0xFF).toDouble()
            v = v * 256.0 + byte
        }
        val top = 2.0.pow(8 * sz)
        if (v == (if (signed) top / 2 - 1 else top - 1)) return Double.NaN
        if (signed && v >= top / 2) v -= top
        return v
    }

    fun u8(i: Int): Int = if (i in b.indices) b[i].toInt() and 0xFF else 0

    val hs = u8(0)
    val dataSize = rd(4, 4, false)
    val end = minOf(hs + (if (dataSize.isNaN()) 0 else dataSize.toInt()), b.size)

    class Def(val big: Boolean, val gm: Double, val fn: IntArray, val fs: IntArray, val dev: Int)

    val defs = HashMap<Int, Def>()
    val w20 = linkedMapOf("ts" to 253, "hr" to 3, "lat" to 0, "lon" to 1, "alt" to 2, "dist" to 5,
        "spd" to 6, "espd" to 73, "ealt" to 78, "cad" to 4)
    val w18 = linkedMapOf("start" to 2, "elapsed" to 7, "timer" to 8, "dist" to 9, "kcal" to 11,
        "avg_hr" to 16, "max_hr" to 17, "sport" to 5, "sub" to 6, "te" to 24)
    val recs = ArrayList<Map<String, Double>>()
    var ses: Map<String, Double>? = null
    var sesName: String? = null

    var p = hs
    while (p < end) {
        val h = u8(p); p++
        val comp = (h and 0x80) != 0
        if (!comp && (h and 0x40) != 0) {                                  // definition message
            val lt = h and 0x0F
            val big = u8(p + 1) == 1
            val gm = rd(p + 2, 2, big)
            val nf = u8(p + 4); p += 5
            val fn = IntArray(nf); val fs = IntArray(nf)
            for (i in 0 until nf) { fn[i] = u8(p); fs[i] = u8(p + 1); p += 3 }
            var dev = 0
            if ((h and 0x20) != 0) {
                val nd = u8(p); p++
                if (nd > 0) { for (i in 0 until nd) dev += u8(p + 3 * i + 1); p += 3 * nd }
            }
            defs[lt] = Def(big, gm, fn, fs, dev)
            continue
        }
        val lt = if (comp) (h and 0x60) shr 5 else h and 0x0F
        val d = defs[lt] ?: break
        val offs = IntArray(d.fs.size)
        var acc = p
        for (i in d.fs.indices) { offs[i] = acc; acc += d.fs[i] }

        fun getf(wanted: Map<String, Int>, signed: Set<String> = emptySet()): Map<String, Double> {
            val out = HashMap<String, Double>()
            for ((k, num) in wanted) {
                val i = d.fn.indexOf(num)
                out[k] = if (i >= 0 && d.fs[i] <= 4) rd(offs[i], d.fs[i], d.big, k in signed) else Double.NaN
            }
            return out
        }

        if (!d.gm.isNaN() && d.gm == 20.0) {
            recs.add(getf(w20, setOf("lat", "lon")))
        } else if (!d.gm.isNaN() && d.gm == 18.0 && ses == null) {
            val i = d.fn.indexOf(110)
            if (i >= 0 && offs[i] + d.fs[i] <= b.size) {
                val raw = b.copyOfRange(offs[i], offs[i] + d.fs[i]).filter { it.toInt() != 0 }.toByteArray()
                sesName = if (raw.isEmpty()) null else String(raw, Charsets.UTF_8)
            }
            ses = getf(w18)
        }
        p += d.fs.sum() + d.dev
    }
    val rows = recs.filter { it["ts"]?.isNaN() == false }
    if (rows.isEmpty()) return null

    fun pick(a: Double, bb: Double) = if (!a.isNaN()) a else bb
    val rec = rows.map { r ->
        val hr = r["hr"]!!
        FitRec(
            t = r["ts"]!! + FIT_EPOCH,
            hr = if (!hr.isNaN() && hr in 25.0..230.0) hr else Double.NaN,
            speed = pick(r["espd"]!!, r["spd"]!!) / 1000.0,
            alt = pick(r["ealt"]!!, r["alt"]!!) / 5.0 - 500.0,
            dist = r["dist"]!! / 100.0,
            cad = r["cad"]!!.let { if (!it.isNaN() && it > 0) it else Double.NaN },
            lat = r["lat"]!! * 180.0 / 2.0.pow(31),
            lon = r["lon"]!! * 180.0 / 2.0.pow(31),
        )
    }
    val s = ses
    val tMin = rec.minOf { it.t }; val tMax = rec.maxOf { it.t }
    val start = if (s != null && s["start"]?.isNaN() == false) s["start"]!! + FIT_EPOCH else tMin
    val sub = s?.get("sub") ?: Double.NaN
    val sp = s?.get("sport") ?: Double.NaN
    val label = if (!sub.isNaN() && sub == 95.0) "Badminton" else when (if (sp.isNaN()) -1 else sp.toInt()) {
        1 -> "Running"; 2 -> "Cycling"; 5 -> "Swimming"; 11 -> "Walking"; 64 -> "Racket sport"; else -> "Workout"
    }
    val timerMs = s?.get("timer")?.takeIf { !it.isNaN() }
        ?: s?.get("elapsed")?.takeIf { !it.isNaN() } ?: ((tMax - tMin) * 1000.0)
    return FitResult(
        start = start, name = sesName, sport = label, dur = timerMs / 1000.0,
        kcal = s?.get("kcal") ?: Double.NaN, dist = (s?.get("dist") ?: Double.NaN) / 100.0,
        te = (s?.get("te") ?: Double.NaN) / 10.0, rec = rec,
    )
}
