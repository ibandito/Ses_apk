package ua.ses.grafik

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.text.Html
import android.widget.RemoteViews
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.util.Calendar
import kotlin.concurrent.thread

class ScheduleWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_REFRESH = "ua.ses.grafik.ACTION_REFRESH"
        const val PREFS_NAME = "ses_widget_prefs"
        const val API_URL = "https://script.google.com/macros/s/AKfycbwQxuUPInueZoOEedG1Yv5YI_LIzqK_z2ybfdL__dw152LXYd-r0mGtaLwdP_R--DKr/exec?action=getSchedule"

        fun updateSingleWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val empRow = prefs.getInt("emp_row_$widgetId", -1)
            val empName = prefs.getString("emp_name_$widgetId", "Усі") ?: "Усі"
            val opacityPercent = prefs.getInt("opacity_$widgetId", 85)

            val views = RemoteViews(context.packageName, R.layout.widget_schedule)

            val alpha = (opacityPercent * 255) / 100
            views.setInt(R.id.widget_bg_layer, "setImageAlpha", alpha)

            val appIntent = Intent(context, MainActivity::class.java)
            val appPending = PendingIntent.getActivity(
                context, widgetId, appIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, appPending)

            val cfgIntent = Intent(context, WidgetConfigActivity::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val cfgPending = PendingIntent.getActivity(
                context, 200 + widgetId, cfgIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_settings, cfgPending)

            val refreshIntent = Intent(context, ScheduleWidgetProvider::class.java).apply {
                action = ACTION_REFRESH
            }
            val refreshPending = PendingIntent.getBroadcast(
                context, 100 + widgetId, refreshIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_refresh, refreshPending)

            manager.updateAppWidget(widgetId, views)

            thread {
                try {
                    val raw = URL("$API_URL&t=${System.currentTimeMillis()}").readText()
                    val json = JSONObject(raw)
                    if (!json.optBoolean("ok", false)) throw Exception("Помилка API")

                    val sheetName = json.optString("sheetName", "Графік")
                    val values = json.getJSONArray("values")
                    val backgrounds = json.getJSONArray("backgrounds")
                    val notesRow = values.getJSONArray(3)
                    val daysRow = values.getJSONArray(4)

                    val calToday = Calendar.getInstance()
                    val todayStr = calToday.get(Calendar.DAY_OF_MONTH).toString()
                    val calTomorrow = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, 1) }
                    val tomorrowStr = calTomorrow.get(Calendar.DAY_OF_MONTH).toString()

                    val todayCol = findDayCol(daysRow, todayStr)
                    val tomorrowCol = findDayCol(daysRow, tomorrowStr)
                    val (todayOpen, todayClose) = if (todayCol != -1) parseMallHours(notesRow.optString(todayCol)) else Pair(10, 21)
                    val (tomOpen, tomClose) = if (tomorrowCol != -1) parseMallHours(notesRow.optString(tomorrowCol)) else Pair(10, 21)

                    val timeStr = String.format("%02d:%02d", calToday.get(Calendar.HOUR_OF_DAY), calToday.get(Calendar.MINUTE))

                    if (empRow in 6..9) {
                        val realName = values.getJSONArray(empRow).optString(1).trim().ifEmpty { empName }
                        views.setTextViewText(R.id.widget_title, "SES • $realName")

                        val todayHtml = if (todayCol != -1) {
                            val st = formatNiceStatus(
                                values.getJSONArray(empRow).optString(todayCol).trim(),
                                backgrounds.getJSONArray(empRow).optString(todayCol).trim(),
                                todayOpen,
                                todayClose
                            )
                            "<font color='#94A3B8'>Сьогодні ви</font> <b>$st</b>"
                        } else {
                            "<font color='#94A3B8'>Сьогодні:</font> немає в «$sheetName»"
                        }

                        val tomorrowHtml = if (tomorrowCol != -1) {
                            val st = formatNiceStatus(
                                values.getJSONArray(empRow).optString(tomorrowCol).trim(),
                                backgrounds.getJSONArray(empRow).optString(tomorrowCol).trim(),
                                tomOpen,
                                tomClose
                            )
                            "<font color='#94A3B8'>Завтра ви</font> <b>$st</b>"
                        } else {
                            "<font color='#94A3B8'>Завтра:</font> немає в «$sheetName»"
                        }

                        views.setTextViewText(
                            R.id.widget_body,
                            Html.fromHtml("$todayHtml<br>$tomorrowHtml", Html.FROM_HTML_MODE_LEGACY)
                        )
                    } else {
                        views.setTextViewText(R.id.widget_title, "SES • Сьогодні, $todayStr число")
                        if (todayCol == -1) {
                            views.setTextViewText(R.id.widget_body, "Дату не знайдено в «$sheetName»")
                        } else {
                            val lines = mutableListOf<String>()
                            for (r in 6..9) {
                                val name = values.getJSONArray(r).optString(1).trim()
                                if (name.isEmpty()) continue
                                val st = formatNiceStatus(
                                    values.getJSONArray(r).optString(todayCol).trim(),
                                    backgrounds.getJSONArray(r).optString(todayCol).trim(),
                                    todayOpen,
                                    todayClose
                                )
                                lines.add("<font color='#E2E8F0'><b>$name</b></font> <font color='#64748B'>—</font> $st")
                            }
                            views.setTextViewText(
                                R.id.widget_body,
                                Html.fromHtml(lines.joinToString("<br>"), Html.FROM_HTML_MODE_LEGACY)
                            )
                        }
                    }

                    views.setTextViewText(R.id.widget_footer, "Оновлено о $timeStr")
                } catch (_: Exception) {
                    views.setTextViewText(R.id.widget_body, "Немає зв'язку з таблицею")
                    views.setTextViewText(R.id.widget_footer, "Натисни ↻ для повтору")
                }
                manager.updateAppWidget(widgetId, views)
            }
        }

        private fun findDayCol(daysRow: JSONArray, dayStr: String): Int {
            for (c in 4..34) {
                if (daysRow.optString(c).trim() == dayStr) return c
            }
            return -1
        }

        private fun parseMallHours(note: String): Pair<Int, Int> {
            val regex = Regex("""(\d{1,2})(?::00)?\s*[-–—]\s*(\d{1,2})(?::00)?""")
            val match = regex.find(note) ?: return Pair(10, 21)
            val openH = match.groupValues[1].toIntOrNull() ?: 10
            val closeH = match.groupValues[2].toIntOrNull() ?: 21
            return if (openH in 0..23 && closeH in (openH + 1)..24) Pair(openH, closeH) else Pair(10, 21)
        }

        private fun formatNiceStatus(rawVal: String, hex: String, openH: Int = 10, closeH: Int = 21): String {
            val v = rawVal.uppercase()
            val color = classifyColor(hex)
            val num = v.toIntOrNull()

            return when {
                v == "Л" -> "<font color='#C084FC'>на лікарняному</font>"
                v == "В" && color == "red" -> "<font color='#F87171'>Вихідний</font>"
                v == "В" -> "<font color='#C084FC'>у відпустці</font>"
                color == "red" -> "<font color='#F87171'>Вихідний</font>"
                color == "blue" -> {
                    val start = if (num != null) maxOf(openH, closeH - (num + 1)) else maxOf(openH, closeH - 10)
                    "<font color='#60A5FA'>з $start до $closeH</font>"
                }
                color == "beige" -> {
                    val end = if (num != null) minOf(closeH, openH + (num + 1)) else minOf(closeH, openH + 10)
                    "<font color='#FACC15'>з $openH до $end</font>"
                }
                color == "green" -> "<font color='#4ADE80'>з $openH до $closeH</font>"
                v.isNotEmpty() -> "<font color='#4ADE80'>$v год.</font>"
                else -> "<font color='#64748B'>—</font>"
            }
        }

        private fun classifyColor(hex: String): String {
            return try {
                val clean = if (hex.startsWith("#")) hex else "#$hex"
                if (clean.length != 7 || clean.equals("#ffffff", true)) return "none"
                val c = Color.parseColor(clean)
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                when {
                    r - g > 40 && r - b > 40 -> "red"
                    g - r > 15 && g - b > 15 -> "green"
                    b - r > 20 -> "blue"
                    r - b > 15 -> "beige"
                    else -> "none"
                }
            } catch (_: Exception) {
                "none"
            }
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) updateSingleWidget(context, manager, id)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, ScheduleWidgetProvider::class.java))
            onUpdate(context, manager, ids)
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        for (id in appWidgetIds) {
            prefs.remove("emp_row_$id")
            prefs.remove("emp_name_$id")
            prefs.remove("opacity_$id")
        }
        prefs.apply()
    }
}
