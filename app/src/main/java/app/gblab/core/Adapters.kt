package app.gblab.core

/*
 * Device adapters (R: adapt_huawei, adapt_huami, merge_parts).
 * Gadgetbridge stores every brand in its own tables. Each adapter converts its tables into one common
 * shape so everything downstream is brand independent. Add a new brand by writing one more adapt function.
 */

private fun commonTables(q: Query): Triple<Row?, Row?, List<Row>> = Triple(
    q("USER", "SELECT BIRTHDAY b, GENDER g FROM USER LIMIT 1").firstOrNull(),
    q("USER_ATTRIBUTES", "SELECT STEPS_GOAL_SPD g FROM USER_ATTRIBUTES ORDER BY _id DESC LIMIT 1").firstOrNull(),
    q("DEVICE", "SELECT NAME name, MODEL model FROM DEVICE"),
)

fun adaptHuawei(q: Query): Parts {
    val act = q(
        "HUAWEI_ACTIVITY_SAMPLE",
        "SELECT TIMESTAMP ts, OTHER_TIMESTAMP ots, SOURCE src, RAW_KIND kind, STEPS steps, CALORIES cal, DISTANCE dist, " +
            "SPO spo, HEART_RATE hr, RESTING_HEART_RATE rhr FROM HUAWEI_ACTIVITY_SAMPLE WHERE OTHER_TIMESTAMP > TIMESTAMP",
    ).map {
        ActRow(it.lng("ts"), it.lng("ots"), it.int("src"), it.int("kind"), it.int("steps"),
            it.int("cal"), it.int("dist"), it.int("spo"), it.int("hr"), it.int("rhr"))
    }
    val stress = q("HUAWEI_STRESS_SAMPLE", "SELECT TIMESTAMP/1000 ts, STRESS stress, LEVEL level FROM HUAWEI_STRESS_SAMPLE")
        .map { StressRow(it.dbl("ts"), it.dbl("stress"), it.int("level")) }
    val (user, goal, device) = commonTables(q)
    return Parts(
        act = act, stress = stress,
        wk = q("HUAWEI_WORKOUT_SUMMARY_SAMPLE", "SELECT * FROM HUAWEI_WORKOUT_SUMMARY_SAMPLE"),
        wd = q("HUAWEI_WORKOUT_DATA_SAMPLE", "SELECT * FROM HUAWEI_WORKOUT_DATA_SAMPLE"),
        pace = q("HUAWEI_WORKOUT_PACE_SAMPLE", "SELECT WORKOUT_ID id, PACE_INDEX idx, DISTANCE dist, TYPE type, PACE pace FROM HUAWEI_WORKOUT_PACE_SAMPLE"),
        base = q("BASE_ACTIVITY_SUMMARY", "SELECT NAME name, START_TIME/1000 s, ACTIVITY_KIND kind FROM BASE_ACTIVITY_SUMMARY"),
        user = user, goal = goal, device = device,
        hrv = q("HUAWEI_HRV_VALUE_SAMPLE", "SELECT TIMESTAMP ts, VALUE v FROM HUAWEI_HRV_VALUE_SAMPLE"),
        temp = q("HUAWEI_TEMPERATURE_SAMPLE", "SELECT TIMESTAMP ts, TEMPERATURE t FROM HUAWEI_TEMPERATURE_SAMPLE"),
        sstage = q("HUAWEI_SLEEP_STAGE_SAMPLE", "SELECT TIMESTAMP/1000 ts, STAGE stage FROM HUAWEI_SLEEP_STAGE_SAMPLE"),
        sstat = q("HUAWEI_SLEEP_STATS_SAMPLE", "SELECT * FROM HUAWEI_SLEEP_STATS_SAMPLE"),
        apnea = q("HUAWEI_SLEEP_APNEA_SAMPLE", "SELECT TIMESTAMP ts, LAST_TIMESTAMP lts, LEVEL lv FROM HUAWEI_SLEEP_APNEA_SAMPLE"),
        ecg = q("HUAWEI_ECG_SUMMARY_SAMPLE", "SELECT ECG_ID id, START_TIMESTAMP ts, END_TIMESTAMP ets, AVERAGE_HEART_RATE hr, ARRHYTHMIA_TYPE a FROM HUAWEI_ECG_SUMMARY_SAMPLE"),
        ecgd = q("HUAWEI_ECG_DATA_SAMPLE", "SELECT ECG_ID id, TIME_DELTA td, VALUE v FROM HUAWEI_ECG_DATA_SAMPLE WHERE ECG_ID IN (SELECT ECG_ID FROM HUAWEI_ECG_SUMMARY_SAMPLE ORDER BY START_TIMESTAMP DESC LIMIT 12)"),
        emo = q("HUAWEI_EMOTIONS_SAMPLE", "SELECT TIMESTAMP ts, VALENCE_CHARACTER val, AROUSAL_CHARACTER aro FROM HUAWEI_EMOTIONS_SAMPLE"),
        batt = q("BATTERY_LEVEL", "SELECT TIMESTAMP ts, LEVEL lvl FROM BATTERY_LEVEL"),
        family = "huawei",
    )
}

/** R: json_val - first "value" of a named object inside a JSON string, without a JSON parser. */
fun jsonVal(txt: Any?, key: String): Double {
    val s = txt as? String ?: return Double.NaN
    val m = Regex("\"" + Regex.escape(key) + "\"\\s*:\\s*\\{[^}]*?\"value\"\\s*:\\s*(-?[0-9.]+)").find(s) ?: return Double.NaN
    return m.groupValues[1].toDoubleOrNull() ?: Double.NaN
}

/**
 * Huami: Amazfit, Zepp OS watches, Mi Band up to 7. Minute rows already carry steps and heart rate; sleep stages are
 * written by Gadgetbridge as RAW_KIND 120 light, 121 deep, 122 REM, 112 wake marker.
 */
fun adaptHuami(q: Query): Parts {
    val cols = "SELECT TIMESTAMP, DEVICE_ID, STEPS, RAW_KIND, HEART_RATE FROM "
    val all = q("MI_BAND_ACTIVITY_SAMPLE", cols + "MI_BAND_ACTIVITY_SAMPLE") +
        q("HUAMI_EXTENDED_ACTIVITY_SAMPLE", cols + "HUAMI_EXTENDED_ACTIVITY_SAMPLE")
    if (all.isEmpty()) return Parts(family = "huami")
    val dev = all.groupingBy { it.int("DEVICE_ID") }.eachCount().maxByOrNull { it.value }!!.key
    val x = all.filter { it.int("DEVICE_ID") == dev }.distinctBy { it.lng("TIMESTAMP") }.sortedBy { it.lng("TIMESTAMP") }

    val tsArr = LongArray(x.size) { x[it].lng("TIMESTAMP") }
    val spoArr = IntArray(x.size) { -1 }
    val rhrArr = IntArray(x.size) { -1 }

    q("HUAMI_SPO2_SAMPLE", "SELECT * FROM HUAMI_SPO2_SAMPLE").forEach { r ->
        val i = findInterval(tsArr, tsec2(r.dbl("TIMESTAMP")))
        val v = r.firstDbl("SPO2", "SPO_2", "VALUE")
        if (i > 0 && !v.isNaN() && v > 0 && v <= 100) spoArr[i - 1] = v.toInt()
    }
    q("HUAMI_HEART_RATE_RESTING_SAMPLE", "SELECT * FROM HUAMI_HEART_RATE_RESTING_SAMPLE").forEach { r ->
        val i = findInterval(tsArr, tsec2(r.dbl("TIMESTAMP")))
        val v = r.dbl("HEART_RATE")
        if (i > 0 && !v.isNaN() && v > 0 && v < 255) rhrArr[i - 1] = v.toInt()
    }
    val minute = x.indices.map { i ->
        val steps = x[i].int("STEPS")
        ActRow(tsArr[i], tsArr[i] + 60, 11, -1, if (steps != NA_I && steps < 0) -1 else steps, -1, -1, spoArr[i], x[i].int("HEART_RATE"), rhrArr[i])
    }

    // sleep: canonical codes 6 light, 7 deep, 9 REM, 8 wake
    val kc = mapOf(120 to 6, 121 to 7, 122 to 9, 112 to 8)
    val sl = x.filter { it.int("RAW_KIND") in kc }
    val seg = ArrayList<ActRow>()
    if (sl.isNotEmpty()) {
        var gStart = sl[0].lng("TIMESTAMP"); var gLast = gStart; var gCode = kc[sl[0].int("RAW_KIND")]!!
        for (i in 1 until sl.size) {
            val t = sl[i].lng("TIMESTAMP"); val c = kc[sl[i].int("RAW_KIND")]!!
            if (t - gLast != 60L || c != gCode) {
                seg.add(ActRow(gStart, gLast + 60, 13, gCode, -1, -1, -1, -1, -1, -1))
                gStart = t; gCode = c
            }
            gLast = t
        }
        seg.add(ActRow(gStart, gLast + 60, 13, gCode, -1, -1, -1, -1, -1, -1))
    }

    val stress = q("HUAMI_STRESS_SAMPLE", "SELECT * FROM HUAMI_STRESS_SAMPLE").mapNotNull { r ->
        val v = r.firstDbl("STRESS", "VALUE")
        if (v.isNaN() || v <= 0) null
        else StressRow(tsec2(r.dbl("TIMESTAMP")), v, findInterval(doubleArrayOf(0.0, 26.0, 51.0, 76.0), v))
    }

    val bs = q("BASE_ACTIVITY_SUMMARY", "SELECT _id id, NAME name, START_TIME st, END_TIME en, ACTIVITY_KIND kind, SUMMARY_DATA js, DEVICE_ID dev FROM BASE_ACTIVITY_SUMMARY")
        .filter { it.int("dev") == dev }
    val wk = bs.map {
        val s0 = tsec2(it.dbl("st")); val e0 = tsec2(it.dbl("en"))
        mapOf<String, Any?>("WORKOUT_ID" to 1e6 + it.dbl("id"), "START_TIMESTAMP" to s0, "END_TIMESTAMP" to e0,
            "TOTAL_TIME" to e0 - s0, "CALORIES" to jsonVal(it["js"], "caloriesBurnt"), "DISTANCE" to jsonVal(it["js"], "distanceMeters"))
    }
    val base = bs.map { mapOf<String, Any?>("name" to it["name"], "s" to tsec2(it.dbl("st")), "kind" to it["kind"]) }
    val (user, goal, device) = commonTables(q)
    return Parts(act = minute + seg, stress = stress, wk = wk, base = base, user = user, goal = goal, device = device, family = "huami")
}

/** R: merge_parts. [parts] must be ordered newest first so the newest copy of a duplicate is kept. */
fun mergeParts(parts: List<Parts>): Parts {
    fun <T> flat(sel: (Parts) -> List<T>): List<T> = parts.flatMap(sel)
    fun dedupe(rows: List<Row>, vararg keys: String): List<Row> = rows.distinctBy { r -> keys.map { r[it] } }
    return Parts(
        act = flat { it.act }.distinctBy { it.src to it.ts },
        stress = flat { it.stress }.distinctBy { it.ts },
        wk = dedupe(flat { it.wk }, "START_TIMESTAMP"),
        wd = flat { it.wd }, pace = flat { it.pace },
        base = dedupe(flat { it.base }, "s"),
        user = parts.firstNotNullOfOrNull { it.user }, goal = parts.firstNotNullOfOrNull { it.goal },
        device = dedupe(flat { it.device }, "name", "model"),
        hrv = dedupe(flat { it.hrv }, "ts"), temp = dedupe(flat { it.temp }, "ts"),
        sstage = dedupe(flat { it.sstage }, "ts"), sstat = dedupe(flat { it.sstat }, "TIMESTAMP"),
        apnea = dedupe(flat { it.apnea }, "ts"), ecg = dedupe(flat { it.ecg }, "ts"), ecgd = flat { it.ecgd },
        emo = dedupe(flat { it.emo }, "ts"), batt = dedupe(flat { it.batt }, "ts", "dbf"),
        family = parts.map { it.family }.distinct().joinToString("+"),
    )
}
