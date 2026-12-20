package ua.ses.grafik

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.net.URL
import kotlin.concurrent.thread

class WidgetConfigActivity : AppCompatActivity() {

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var selectedOpacity = 85 // % непрозорості фону (85% за замовчуванням)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)

        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val prefs = getSharedPreferences(ScheduleWidgetProvider.PREFS_NAME, Context.MODE_PRIVATE)
        selectedOpacity = prefs.getInt("opacity_$appWidgetId", 85)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(48, 64, 48, 48)
        }

        val title = TextView(this).apply {
            text = "Налаштування віджета"
            textSize = 22f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
        }

        // Блок прозорості
        val opacityLabel = TextView(this).apply {
            text = "Непрозорість фону: $selectedOpacity%"
            textSize = 14f
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(0, 32, 0, 12)
        }

        val previewCard = TextView(this).apply {
            text = "Сьогодні ви Вихідний\nЗавтра ви з 10 до 21"
            textSize = 13f
            setTextColor(Color.WHITE)
            setPadding(36, 28, 36, 28)
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 20 }
            layoutParams = params
        }

        fun updatePreviewBg(opacityPercent: Int) {
            val alpha = (opacityPercent * 255) / 100
            val gd = GradientDrawable().apply {
                setColor(Color.argb(alpha, 20, 20, 23))
                cornerRadius = 36f
                setStroke(2, Color.argb(maxOf(40, alpha), 56, 189, 248))
            }
            previewCard.background = gd
        }
        updatePreviewBg(selectedOpacity)

        val seekBar = SeekBar(this).apply {
            max = 100
            progress = selectedOpacity
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    selectedOpacity = value
                    opacityLabel.text = "Непрозорість фону: $value%"
                    updatePreviewBg(value)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }

        val listTitle = TextView(this).apply {
            text = "Обери, що показувати (натисни для збереження):"
            textSize = 14f
            setTextColor(Color.parseColor("#8E8E93"))
            setPadding(0, 36, 0, 20)
        }

        val listLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(listLayout) }

        root.addView(title)
        root.addView(opacityLabel)
        root.addView(previewCard)
        root.addView(seekBar)
        root.addView(listTitle)
        root.addView(scroll)
        setContentView(root)

        addOptionButton(listLayout, "👥 Усі працівники (Сьогодні)", -1, "Усі")

        val loading = TextView(this).apply {
            text = "Завантаження списку працівників..."
            setTextColor(Color.parseColor("#8E8E93"))
            textSize = 14f
            setPadding(0, 24, 0, 12)
        }
        listLayout.addView(loading)

        thread {
            val employees = mutableListOf<Pair<Int, String>>()
            try {
                val raw = URL("${ScheduleWidgetProvider.API_URL}&t=${System.currentTimeMillis()}").readText()
                val json = JSONObject(raw)
                val values = json.getJSONArray("values")
                for (r in 6..9) {
                    val name = values.getJSONArray(r).optString(1).trim()
                    if (name.isNotEmpty()) employees.add(Pair(r, name))
                }
            } catch (_: Exception) {}

            runOnUiThread {
                listLayout.removeView(loading)
                if (employees.isEmpty()) {
                    val err = TextView(this).apply {
                        text = "Не вдалося завантажити імена (перевір інтернет)."
                        setTextColor(Color.parseColor("#F87171"))
                        textSize = 13f
                    }
                    listLayout.addView(err)
                } else {
                    for ((rowIdx, name) in employees) {
                        addOptionButton(listLayout, "👤 $name (Сьогодні + Завтра)", rowIdx, name)
                    }
                }
            }
        }
    }

    private fun addOptionButton(parent: LinearLayout, label: String, rowIndex: Int, name: String) {
        val btn = Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 15f
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1C1C22"))
                cornerRadius = 28f
                setStroke(2, Color.parseColor("#2E2E36"))
            }
            setPadding(36, 28, 36, 28)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 18 }
            setOnClickListener { saveAndFinish(rowIndex, name) }
        }
        parent.addView(btn)
    }

    private fun saveAndFinish(rowIndex: Int, empName: String) {
        val prefs = getSharedPreferences(ScheduleWidgetProvider.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putInt("emp_row_$appWidgetId", rowIndex)
            .putString("emp_name_$appWidgetId", empName)
            .putInt("opacity_$appWidgetId", selectedOpacity)
            .apply()

        val manager = AppWidgetManager.getInstance(this)
        ScheduleWidgetProvider.updateSingleWidget(this, manager, appWidgetId)

        val resultValue = Intent().apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        }
        setResult(RESULT_OK, resultValue)
        finish()
    }
}
