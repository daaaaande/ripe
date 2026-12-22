package app.gblab.core

/** A daily metric that can be trended, correlated and explored (R: TREND / CMET, the subset available so far). */
class Metric(val id: String, val label: String, val better: String, val dig: Int, val sel: (Daily) -> Double)

val METRICS = listOf(
    Metric("steps", "Steps / day", "up", 0) { it.steps.toDouble() },
    Metric("core", "Walking-bout steps / day", "up", 0) { it.core.toDouble() },
    Metric("arte", "Probable arm-movement steps / day", "down", 0) { it.arte.toDouble() },
    Metric("mvpa", "Moderate+ minutes (HR) / day", "up", 0) { it.mvpa.toDouble() },
    Metric("mem", "Moderate-equivalent minutes", "up", 0) { it.mem.toDouble() },
    Metric("kcal", "Active kcal", "up", 0) { it.kcal },
    Metric("asleep_h", "Sleep (h / night)", "up", 1) { it.asleepH },
    Metric("eff", "Sleep efficiency (%)", "up", 0) { it.eff },
    Metric("deep_pct", "Deep sleep share (%, device estimate)", "up", 0) { it.deepPct },
    Metric("mid_h", "Sleep midpoint (clock h, 24+ = after midnight)", "neutral", 1) { it.midH },
    Metric("hr_night", "Sleeping HR nadir (bpm)", "down", 0) { it.hrNight },
    Metric("rhr_w", "Watch resting HR (bpm)", "down", 0) { it.rhrW },
    Metric("hr_sleep", "Median sleeping HR (bpm)", "down", 0) { it.hrSleep },
    Metric("hr_sed", "Resting HR awake, sitting still (bpm)", "down", 0) { it.hrSed },
    Metric("hr_gap", "Awake minus asleep resting HR (bpm)", "up", 0) { it.hrSed - it.hrSleep },
    Metric("hr_awake", "Median daytime HR (bpm)", "neutral", 0) { it.hrAwake },
    Metric("hr_p5", "Daily 5th percentile HR (bpm)", "down", 0) { it.hrP5 },
    Metric("hr_max", "Daily maximum HR (bpm)", "neutral", 0) { it.hrMax },
    Metric("dip", "Nocturnal HR dip (%)", "up", 1) { it.dip },
    Metric("stress", "Stress score", "down", 0) { it.stress },
    Metric("spo_mean", "SpO2 mean (%)", "up", 1) { it.spoMean },
    Metric("vo2", "Fitness proxy: VO2max (Uth)", "up", 1) { it.vo2 },
)

fun metricById(id: String): Metric = METRICS.firstOrNull { it.id == id } ?: METRICS[0]
