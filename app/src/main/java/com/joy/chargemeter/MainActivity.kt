package com.joy.chargemeter

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale
import kotlin.math.abs

class MainActivity : Activity() {

    private lateinit var tvBigMa: TextView
    private lateinit var tvWatt: TextView
    private lateinit var tvQualityBadge: TextView
    private lateinit var graphView: SparkGraphView

    private lateinit var tvLevel: TextView
    private lateinit var tvTemp: TextView
    private lateinit var tvVolt: TextView
    private lateinit var tvPlug: TextView
    private lateinit var tvHealth: TextView
    private lateinit var tvPeak: TextView

    private val historyMa = ArrayList<Float>()
    private var peakChargeMa = 0
    private var minChargeMa = Int.MAX_VALUE
    private val handler = Handler(Looper.getMainLooper())

    private val tickTask = object : Runnable {
        override fun run() {
            readAndUpdate()
            handler.postDelayed(this, 1000L)
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            readAndUpdate(intent)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        handler.post(tickTask)
    }

    override fun onPause() {
        handler.removeCallbacks(tickTask)
        try {
            unregisterReceiver(batteryReceiver)
        } catch (_: Exception) {
        }
        super.onPause()
    }

    private fun readAndUpdate(stickyIntent: Intent? = null) {
        val intent = stickyIntent ?: registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager

        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val pct = (level * 100) / scale

        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
        val tempC = tempTenths / 10f
        val voltMv = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
        val healthInt = intent.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)

        val rawMicro = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        // Most Android devices report microamperes; some report milliamperes
        var ma = if (abs(rawMicro) > 10_000) rawMicro / 1000 else rawMicro
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || plugged != 0
        if (isCharging && ma < 0) ma = -ma
        if (!isCharging && ma > 0) ma = -ma

        val absMa = abs(ma)
        val watts = (absMa * (voltMv / 1000f)) / 1000f

        if (isCharging && ma > peakChargeMa) peakChargeMa = ma
        if (isCharging && ma > 0 && ma < minChargeMa) minChargeMa = ma

        historyMa.add(ma.toFloat())
        if (historyMa.size > 45) historyMa.removeAt(0)
        graphView.setData(historyMa, isCharging)

        val sign = if (ma > 0) "+" else ""
        tvBigMa.text = "$sign$ma mA"
        tvBigMa.setTextColor(
            Color.parseColor(
                when {
                    status == BatteryManager.BATTERY_STATUS_FULL -> "#34D399"
                    isCharging && ma >= 1500 -> "#34D399"
                    isCharging && ma >= 600 -> "#FBBF24"
                    isCharging -> "#FB923C"
                    else -> "#F87171"
                }
            )
        )

        tvWatt.text = String.format(Locale.US, "পাওয়ার: %.1f W  •  ভোল্টেজ: %.2f V", watts, voltMv / 1000f)

        val badgeText: String
        val badgeColor: String
        when {
            status == BatteryManager.BATTERY_STATUS_FULL -> {
                badgeText = "ব্যাটারি ফুল (১০০%)"
                badgeColor = "#10B981"
            }
            isCharging && ma >= 2000 -> {
                badgeText = "সুপার ফাস্ট চার্জিং"
                badgeColor = "#10B981"
            }
            isCharging && ma >= 1000 -> {
                badgeText = "ভালো ফাস্ট চার্জিং"
                badgeColor = "#059669"
            }
            isCharging && ma > 0 -> {
                badgeText = "ধীর চার্জিং (কেবল/অ্যাডাপ্টার দুর্বল হতে পারে)"
                badgeColor = "#D97706"
            }
            isCharging -> {
                badgeText = "চার্জার লাগানো আছে (হিসাব চলছে...)"
                badgeColor = "#64748B"
            }
            else -> {
                badgeText = "ডিসচার্জিং (ব্যাটারি খরচ হচ্ছে)"
                badgeColor = "#DC2626"
            }
        }
        tvQualityBadge.text = badgeText
        tvQualityBadge.background = roundBg(badgeColor, 12)

        tvLevel.text = "$pct%"
        tvTemp.text = String.format(Locale.US, "%.1f °C", tempC)
        tvTemp.setTextColor(Color.parseColor(if (tempC >= 42f) "#F87171" else if (tempC >= 38f) "#FBBF24" else "#34D399"))
        tvVolt.text = "$voltMv mV"

        tvPlug.text = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC চার্জার"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB (PC)"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "ওয়্যারলেস"
            else -> "চার্জার খোলা"
        }

        tvHealth.text = when (healthInt) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "ভালো (Good)"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "অতিরিক্ত গরম!"
            BatteryManager.BATTERY_HEALTH_DEAD -> "দুর্বল/নষ্ট"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "ওভার ভোল্টেজ"
            else -> "স্বাভাবিক"
        }

        val minTxt = if (minChargeMa == Int.MAX_VALUE) "—" else "+$minChargeMa mA"
        tvPeak.text = "সর্বোচ্চ: +$peakChargeMa mA  |  সর্বনিম্ন: $minTxt"
    }

    private fun buildUi() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0B1320"))
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(30), dp(16), dp(24))
        }

        // Header
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(makeText("⚡ ChargeMeter", 22f, "#F8FAFC", bold = true), LinearLayout.LayoutParams(0, -2, 1f))
        val btnResetPeak = Button(this).apply {
            text = "রিসেট"
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.parseColor("#94A3B8"))
            background = roundBg("#162032", 12, "#24324A")
            minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
            setPadding(dp(12), dp(7), dp(12), dp(7))
            setOnClickListener {
                peakChargeMa = 0
                minChargeMa = Int.MAX_VALUE
                historyMa.clear()
                readAndUpdate()
            }
        }
        head.addView(btnResetPeak)
        root.addView(head)
        root.addView(makeText("রিয়েল-টাইম চার্জিং স্পিড ও ব্যাটারি তাপমাত্রা", 12.5f, "#94A3B8").apply {
            setPadding(0, dp(4), 0, dp(14))
        })

        // Big Live Meter Card
        val meterCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = roundBg("#131E30", 22, "#24324A")
            setPadding(dp(16), dp(20), dp(16), dp(18))
        }
        tvBigMa = makeText("0 mA", 42f, "#34D399", bold = true)
        tvWatt = makeText("পাওয়ার: 0.0 W  •  ভোল্টেজ: 0.00 V", 13f, "#94A3B8").apply {
            setPadding(0, dp(4), 0, dp(12))
        }
        tvQualityBadge = makeText("হিসাব চলছে...", 12.5f, "#FFFFFF", bold = true).apply {
            setPadding(dp(14), dp(6), dp(14), dp(6))
            background = roundBg("#334155", 12)
        }
        meterCard.addView(tvBigMa)
        meterCard.addView(tvWatt)
        meterCard.addView(tvQualityBadge)

        graphView = SparkGraphView(this)
        meterCard.addView(graphView, LinearLayout.LayoutParams(-1, dp(110)).apply { topMargin = dp(16) })

        tvPeak = makeText("সর্বোচ্চ: —  |  সর্বনিম্ন: —", 11.5f, "#94A3B8").apply {
            setPadding(0, dp(10), 0, 0)
        }
        meterCard.addView(tvPeak)
        root.addView(meterCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })

        // Stats Grid (2 columns)
        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tvLevel = makeText("0%", 20f, "#F8FAFC", bold = true)
        tvTemp = makeText("0.0 °C", 20f, "#34D399", bold = true)
        row1.addView(statBox("ব্যাটারি চার্জ", tvLevel), weightLp(1f, right = 8))
        row1.addView(statBox("তাপমাত্রা", tvTemp), weightLp(1f))
        root.addView(row1, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })

        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tvPlug = makeText("—", 16f, "#60A5FA", bold = true)
        tvVolt = makeText("0 mV", 16f, "#FBBF24", bold = true)
        row2.addView(statBox("পাওয়ার সোর্স", tvPlug), weightLp(1f, right = 8))
        row2.addView(statBox("ভোল্টেজ", tvVolt), weightLp(1f))
        root.addView(row2, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })

        tvHealth = makeText("ভালো", 16f, "#34D399", bold = true)
        root.addView(statBox("ব্যাটারি হেলথ", tvHealth), LinearLayout.LayoutParams(-1, -2))

        scroll.addView(root)
        setContentView(scroll)
    }

    private fun statBox(label: String, valueView: TextView): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg("#131E30", 16, "#24324A")
            setPadding(dp(14), dp(12), dp(14), dp(12))
            addView(makeText(label, 12f, "#94A3B8"))
            addView(valueView, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4) })
        }
    }

    private fun weightLp(w: Float, right: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w).apply {
            rightMargin = dp(right)
        }

    private fun makeText(txt: String, size: Float, colorHex: String, bold: Boolean = false): TextView {
        return TextView(this).apply {
            text = txt
            textSize = size
            setTextColor(Color.parseColor(colorHex))
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }
    }

    private fun roundBg(colorHex: String, radiusDp: Int, strokeHex: String? = null): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(colorHex))
            cornerRadius = dp(radiusDp).toFloat()
            if (strokeHex != null) setStroke(dp(1), Color.parseColor(strokeHex))
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    private class SparkGraphView(ctx: Context) : View(ctx) {
        private val points = ArrayList<Float>()
        private var charging = false

        private val bgPaint = Paint().apply {
            color = Color.parseColor("#0B1320")
            style = Paint.Style.FILL
        }
        private val gridPaint = Paint().apply {
            color = Color.parseColor("#1E293B")
            strokeWidth = 2f
        }
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        fun setData(data: List<Float>, isCharging: Boolean) {
            points.clear()
            points.addAll(data)
            charging = isCharging
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            canvas.drawRoundRect(0f, 0f, w, h, 24f, 24f, bgPaint)
            canvas.drawLine(0f, h * 0.5f, w, h * 0.5f, gridPaint)

            if (points.size < 2) return
            val vals = points.map { abs(it) }
            val maxV = (vals.maxOrNull() ?: 100f).coerceAtLeast(300f)

            linePaint.color = Color.parseColor(if (charging) "#34D399" else "#F87171")
            val path = Path()
            val pad = 16f
            val stepX = (w - pad * 2) / (points.size - 1).coerceAtLeast(1)
            for (i in vals.indices) {
                val x = pad + i * stepX
                val y = h - pad - ((vals[i] / maxV) * (h - pad * 2))
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            canvas.drawPath(path, linePaint)
        }
    }
}
