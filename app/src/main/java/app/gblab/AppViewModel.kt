package app.gblab

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.gblab.core.Dataset
import app.gblab.core.FitResult
import app.gblab.core.Parts
import app.gblab.core.Settings
import app.gblab.core.buildDataset
import app.gblab.core.mergeParts
import app.gblab.core.readFit
import app.gblab.data.GbImport
import app.gblab.data.SqlSource
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** One stored database: its covered period and whether it is used (a database whose period is already covered by newer ones is skipped). */
class DbInfo(val file: String, val label: String, val from: Long, val to: Long, val used: Boolean, val mb: Double)

sealed interface UiState {
    data object Empty : UiState
    data class Loading(val msg: String) : UiState
    data class Ready(val ds: Dataset) : UiState
    data class Failed(val msg: String) : UiState
}

/** Where a tap on a tile or chip should take the user: a tab and the heading of a block inside it. */
class Jump(val dest: String, val block: String, val night: Int = -1)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("settings", 0)
    private val lock = Mutex()
    private val appCtx: Application get() = getApplication<Application>()

    var settings by mutableStateOf(loadSettings())
        private set
    var state by mutableStateOf<UiState>(UiState.Empty)
        private set
    var note by mutableStateOf("")
        private set
    var rangeDays by mutableStateOf(prefs.getInt("range", 30))
        private set
    var folder by mutableStateOf(prefs.getString("folder", null))
        private set
    var refreshing by mutableStateOf(false)
        private set
    var lastImport by mutableStateOf(prefs.getLong("lastImport", 0L))
        private set
    var fitFiles by mutableStateOf(0)
        private set
    var dbInfos by mutableStateOf<List<DbInfo>>(emptyList())
        private set
    var onboarded by mutableStateOf(prefs.getBoolean("onboarded", false))
        private set
    var jump by mutableStateOf<Jump?>(null)
        private set
    var focusNight by mutableStateOf(-1)
        private set

    /** Selected section per tab (kept while the app runs). */
    val sections = mutableStateMapOf<String, String>()

    private var parts: Parts? = null
    private var fits: List<FitResult> = emptyList()

    init {
        if (!onboarded && GbImport.dbFiles(appCtx).isNotEmpty()) { prefs.edit().putBoolean("onboarded", true).apply(); onboarded = true }
        viewModelScope.launch { lock.withLock { load() } }
    }

    fun finishWelcome() { prefs.edit().putBoolean("onboarded", true).apply(); onboarded = true }
    fun showWelcome() { prefs.edit().putBoolean("onboarded", false).apply(); onboarded = false }

    fun setRange(d: Int) { rangeDays = d; prefs.edit().putInt("range", d).apply() }
    fun goTo(j: Jump) { if (j.night >= 0) focusNight = j.night; jump = j }
    fun jumpDone() { jump = null }

    private fun loadSettings() = Settings(
        theme = prefs.getString("theme", "Dark") ?: "Dark",
        age = prefs.getInt("age", 30),
        male = prefs.getBoolean("male", true),
        realSteps = prefs.getBoolean("real", true),
        stepsGoal = prefs.getInt("goal", 8000),
        need = prefs.getFloat("need", 7.5f).toDouble(),
        actGoal = prefs.getInt("actgoal", 30),
        mapTiles = prefs.getBoolean("tiles", false),
        napsCount = prefs.getBoolean("naps", false),
    )

    fun update(s: Settings) {
        settings = s
        prefs.edit().putString("theme", s.theme).putInt("age", s.age).putBoolean("male", s.male)
            .putBoolean("real", s.realSteps).putInt("goal", s.stepsGoal)
            .putFloat("need", s.need.toFloat()).putInt("actgoal", s.actGoal).putBoolean("tiles", s.mapTiles).putBoolean("naps", s.napsCount).apply()
        viewModelScope.launch { lock.withLock { buildNow() } }
    }

    // ---------------------------------------------------------------- importing
    private fun seenSet(): MutableSet<String> = HashSet(prefs.getStringSet("seen", emptySet()) ?: emptySet())

    private fun saveSeen(s: Set<String>) { prefs.edit().putStringSet("seen", HashSet(s)).putLong("lastImport", System.currentTimeMillis()).apply(); lastImport = System.currentTimeMillis() }

    fun importFiles(uris: List<Uri>) = importJob { GbImport.importFiles(appCtx, uris) }

    fun importFolder(uri: Uri) {
        try { appCtx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e: Exception) { }
        prefs.edit().putString("folder", uri.toString()).apply(); folder = uri.toString()
        importJob { val seen = seenSet(); GbImport.importFolder(appCtx, uri, seen).also { saveSeen(seen) } }
    }

    /** Looks for new exports in the remembered folder (called when the app opens or comes back to the front). */
    fun refresh() {
        val f = folder ?: return
        if (refreshing) return
        viewModelScope.launch {
            lock.withLock {
                refreshing = true
                try {
                    val seen = seenSet()
                    val c = withContext(Dispatchers.IO) { GbImport.importFolder(appCtx, Uri.parse(f), seen) }
                    saveSeen(seen)
                    if (c.db + c.fit > 0) { note = GbImport.summary(c); load() }
                } catch (e: Exception) {
                    note = "The remembered folder could not be read: ${e.message}"
                } finally { refreshing = false }
            }
        }
    }

    fun forgetFolder() { prefs.edit().remove("folder").apply(); folder = null; note = "Folder forgotten (stored data stays)" }

    private fun importJob(work: () -> GbImport.Counter) {
        viewModelScope.launch {
            lock.withLock {
                state = UiState.Loading("Copying files...")
                try {
                    val c = withContext(Dispatchers.IO) { work() }
                    note = GbImport.summary(c)
                    load()
                } catch (e: Exception) {
                    state = UiState.Failed(e.message ?: e.toString())
                }
            }
        }
    }

    fun removeDb(file: String) { viewModelScope.launch { lock.withLock { withContext(Dispatchers.IO) { GbImport.removeDb(appCtx, file) }; note = "Database removed"; load() } } }
    fun clearFits() { viewModelScope.launch { lock.withLock { withContext(Dispatchers.IO) { GbImport.clearFits(appCtx) }; note = "Workout files removed"; load() } } }

    // ---------------------------------------------------------------- loading
    /** Reads the stored databases, newest period first. A database whose whole period is covered by newer ones is skipped (and deleted, it adds nothing). */
    private suspend fun load() {
        val files = GbImport.dbFiles(appCtx)
        if (files.isEmpty()) { dbInfos = emptyList(); parts = null; readFits(); state = UiState.Empty; return }
        state = UiState.Loading("Reading databases...")
        try {
            withContext(Dispatchers.IO) {
                val infos = files.map { f -> val r = runCatching { SqlSource(f).use { it.range() } }.getOrNull(); Triple(f, r, f.length() / 1048576.0) }
                    .sortedByDescending { it.second?.second ?: Long.MAX_VALUE }
                val kept = ArrayList<Pair<Long, Long>>(); val out = ArrayList<DbInfo>(); val use = ArrayList<File>(); var removed = 0
                for ((f, r, mb) in infos) {
                    val covered = r != null && kept.any { it.first <= r.first && it.second >= r.second }
                    if (covered) { if (f.delete()) { removed++; continue } }
                    if (!covered) { use.add(f); if (r != null) kept.add(r) }
                    out.add(DbInfo(f.name, GbImport.dbLabel(f), r?.first ?: 0, r?.second ?: 0, !covered, mb))
                }
                if (removed > 0) note = (if (note.isEmpty()) "" else note + "; ") + "$removed older database(s) removed, covered by newer ones"
                dbInfos = out
                parts = mergeParts(use.map { f ->
                    val p = SqlSource(f).use { it.readParts() }
                    val lab = GbImport.dbLabel(f)
                    p.copy(batt = p.batt.map { it + ("dbf" to lab) })
                })
            }
            readFits()
            buildNow()
        } catch (e: Exception) {
            state = UiState.Failed(e.message ?: e.toString())
        }
    }

    /** Parses the stored .fit files (duplicates by start time are dropped). */
    private suspend fun readFits() {
        val files = GbImport.fitFiles(appCtx)
        fitFiles = files.size
        fits = withContext(Dispatchers.IO) {
            files.mapIndexedNotNull { i, f ->
                if (i % 5 == 0) state = UiState.Loading("Reading workout files ${i + 1} / ${files.size}...")
                runCatching { readFit(f.readBytes()) }.getOrNull()
            }.distinctBy { Math.round(it.start) }
        }
    }

    private suspend fun buildNow() {
        val p = parts ?: return
        state = UiState.Loading("Analysing...")
        state = try {
            val ds = withContext(Dispatchers.Default) { buildDataset(p, settings, fits) }
            if (ds.minutes.isEmpty()) UiState.Failed("No minute data found in this database.") else UiState.Ready(ds)
        } catch (e: Exception) {
            UiState.Failed(e.message ?: e.toString())
        }
    }
}
