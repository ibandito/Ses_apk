package ua.ses.grafik

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import org.json.JSONObject
import java.net.URL
import java.util.Calendar
import kotlin.concurrent.thread

class ScheduleWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_REFRESH = "ua.ses.grafik.ACTION_REFRESH"
        const val API_URL = "https://script.google.com/macros/s/AKfycbwQxuUPInueZoOEedG1Yv5YI_LIzqK_z2ybfdL__dw152LXYd-r0mGtaLwdP_R--DKr/exec?action=getSchedule"
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) {
            updateWidget(context, manager, id)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, ScheduleWidgetProvider::class.java))
            onUpdate(context, manager, ids)
        }
    }

    private fun updateWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
        val views = RemoteViews(context.packageName, R.layout.widget_schedule)

        // Тап по тілу віджета -> відкриває додаток
        val appIntent = Intent(context, MainActivity::class.java)
        val appPending = PendingIntent.getActivity(
            context, 0, appIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_root, appPending)

        // Тап по кнопці оновлення -> оновлює дані
        val refreshIntent = Intent(context, ScheduleWidgetProvider::class.java).apply {
            action = ACTION_REFRESH
        }
        val refreshPending = PendingIntent.getBroadcast(
            context, 1, refreshIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_refresh, refreshPending)

        views.setTextViewText(R.id.widget_body, "Оновлення графіка...")
        manager.updateAppWidget(widgetId, views)

        thread {
            try {
                val raw = URL("$API_URL&t=${System.currentTimeMillis()}").readText()
                val json = JSONObject(raw)
                if (!json.optBoolean("ok", false)) throw Exception("Помилка API")

                val sheetName = json.optString("sheetName", "Графік")
                val values = json.getJSONArray("values")
                val backgrounds = json.getJSONArray("backgrounds")

                val todayStr = Calendar.getInstance().get(Calendar.DAY_OF_MONTH).toString()
                val daysRow = values.getJSONArray(4)
                val dowRow = values.getJSONArray(5)

                var colIdx = -1
                for (c in 4..34) {
                    if (daysRow.optString(c).trim() == todayStr) {
                        colIdx = c
                        break
                    }
                }

                val cal = Calendar.getInstance()
                val timeStr = String.format("%02d:%02d", cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))

                if (colIdx == -1) {
                    views.setTextViewText(R.id.widget_title, "SES • $todayStr число")
                    views.setTextViewText(R.id.widget_body, "Дату не знайдено в «$sheetName»")
                } else {
                    val dow = dowRow.optString(colIdx).trim()
                    views.setTextViewText(R.id.widget_title, "SES • Сьогодні, $todayStr ($dow)")
                    val sb = StringBuilder()

                    for (r in 6..9) {
                        val name = values.getJSONArray(r).optString(1).trim()
                        if (name.isEmpty()) continue
                        val cellVal = values.getJSONArray(r).optString(colIdx).trim()
                        val cellBg = backgrounds.getJSONArray(r).optString(colIdx).trim()
                        val status = formatShift(cellVal, cellBg)
                        if (sb.isNotEmpty()) sb.append("\n")
                        sb.append("$name — $status")
                    }
                    views.setTextViewText(R.id.widget_body, sb.toString())
                }
                views.setTextViewText(R.id.widget_footer, "Оновлено о $timeStr")
            } catch (e: Exception) {
                views.setTextViewText(R.id.widget_body, "Немає зв'язку з таблицею")
                views.setTextViewText(R.id.widget_footer, "Натисни ↻ для повтору")
            }
            manager.updateAppWidget(widgetId, views)
        }
    }

    private fun formatShift(rawVal: String, hex: String): String {
        val v = rawVal.uppercase()
        val color = classifyColor(hex)
        val num = v.toIntOrNull()

        if (v == "Л") return "🏥 Лікарняний"
        if (v == "В") return if (color == "red") "🔴 Вихідний" else "🏖 Відпустка"
        if (color == "red") return "🔴 Вихідний"
        if (color == "blue") {
            val start = if (num != null) maxOf(10, 21 - (num + 1)) else 11
            return "🔵 $start:00–21:00"
        }
        if (color == "beige") {
            val end = if (num != null) minOf(21, 10 + (num + 1)) else 20
            return "🟡 10:00–$end:00"
        }
        if (color == "green") return "🟢 10:00–21:00"
        return if (v.isNotEmpty()) "🟢 $v год." else "⚪ —"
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
