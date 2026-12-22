# Porting plan: R Shiny (app_v3.R + insights.R) -> Kotlin / Compose

Rule: the R code is the specification. Pure logic lives in `core/` (no Android imports, unit tested);
`data/` talks to Android (SQLite, file picker); `ui/` is Compose only.

Layout: width class Compact = phone (bottom navigation, one chart per row);
Medium/Expanded = tablet or landscape (navigation rail, two charts per row, extra tiles).

## Mapping
| R | Kotlin |
|---|---|
| fix_hr, tsec2, mn/md/mx/qq, roll_fun | core/Util.kt |
| trend_stats, trend_verdict | core/Trend.kt |
| read_fit | core/Fit.kt |
| sleep_sessions, in_sleep, stage_of | core/Sleep.kt |
| hr_metrics | core/HrMetrics.kt |
| adapt_huawei, adapt_huami, merge_parts, json_val | core/Adapters.kt |
| M, SL, M2, classify_steps, Dly | core/Pipeline.kt |
| DBI/RSQLite, fileInput | data/SqlSource.kt, data/GbImport.kt |
| input$... settings | core/Settings (Pipeline.kt) + AppViewModel prefs |

## Layout
Five bottom-bar / rail entries: four plot tabs (Today, Sleep, Heart, Activity) and Data (import, databases, battery, settings).
Every plot tab is one flat scrolling page made of blocks that are built only when you scroll near them:
- Today: Overview (day picker, avocados, tiles, energy reserve, steps and workout minutes vs last month, month radar) | Day | Insights | Report | Explore (patterns, trends, relate any two)
- Sleep: Nights | Stages and pulse | Rhythm and breathing (skin temperature, blood oxygen, latency)
- Heart: Heart rate | Recovery (recovery overview, HRV, skin temperature, stress) | Night and ECG (sleep score, breathing, RDI, apnea, stress in sleep, emotions, ECG)
- Activity: Daily activity | Workouts (calendar, table, viewer, route, form, pace zones) | Training (volume, intensity, load, weekly log, recovery, per-sport trends)

## Data import
Folder or files: databases, zips of databases and .fit files are recognised by content. Importing only adds (same file twice = stored once).
Databases are read newest period first; a database whose whole period is covered by newer ones is skipped. Rows that appear in several are kept once.

## Plot checklist (R output id -> Kotlin). [x] done, [ ] queued
Done: everything listed in the layout above, plus avocados + toast, spider webs (month vs month, weekly/monthly report), watch battery,
energy reserve, insights (change vs previous period, fitness verdict, usual-range bands, cumulative month vs month, explore a pattern, activity mix).
Queued:
- Today: readiness card and vitals-in-range panel (home_week, home_vitals); tiles with trend lines are done
- Activity: total kcal (needs weight and height), watch VO2max, sedentary time (sed_stats), steps per waking hour by weekday, the day on a clock, day in numbers (arcs)
- Explore: correlation map, monthly mean +/- SD, extra colour modes and LOESS
- Insights: bands for HRV / skin temperature / SpO2, pattern table "every relationship tested" with multiple-testing adjustment, the text engine and weekly plan
- Reports: day-by-day small multiples, schedule, workout log, calendar, load, readiness, vitals, HTML download
- Data & methods tables (source, codes, coverage, reference values)
- F-Droid metadata, own package name, licence, tile cache clearing button

## Progress
- [x] 1-3  project, CI, data layer, charts, tabs
- [x] 5    workout model, .fit import, Workouts
- [x] 7a   insight plots
- [x] 8    reorganised into four flat plot tabs, folder import of all databases, advanced data plots (HRV, temperature, SpO2, ECG, emotions, apnea)
- [ ] 4    verify numbers against R (golden CSVs)
- [ ] 6    remaining queued items above

## Known gaps
- Never compiled in the authoring environment (no Android SDK there); the user's Android Studio build is the compiler.
- Some plots follow my reading of the R code (daily totals categories, rings goals, trend table columns, energy constants, recovery overview rows, apnea chart). Compare against the R app.
- abiFilters keeps arm64-v8a (phones, tablets) and x86_64 (emulator).
