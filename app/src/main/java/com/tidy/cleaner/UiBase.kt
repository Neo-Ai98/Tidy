package com.tidy.cleaner

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.provider.Settings
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowInsets
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.Executors

class Item(val name: String, val size: Long, val uri: Uri?, val file: File?)

class Bg(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(cv: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        p.shader = LinearGradient(0f, 0f, w, h,
            intArrayOf(0xFF0A0F24.toInt(), 0xFF1A1347.toInt(), 0xFF06222F.toInt()), null, Shader.TileMode.CLAMP)
        cv.drawRect(0f, 0f, w, h, p)
        blob(cv, w * 0.15f, h * 0.12f, w * 0.75f, 0xFF7C4DFF.toInt())
        blob(cv, w * 0.95f, h * 0.42f, w * 0.7f, 0xFF00C2FF.toInt())
        blob(cv, w * 0.25f, h * 0.88f, w * 0.8f, 0xFFFF4F8B.toInt())
    }
    private fun blob(cv: Canvas, x: Float, y: Float, r: Float, color: Int) {
        val clear = color and 0x00FFFFFF
        p.shader = RadialGradient(x, y, r, clear or 0x99000000.toInt(), clear, Shader.TileMode.CLAMP)
        cv.drawCircle(x, y, r, p)
    }
}

open class UiBase : Activity() {
    protected lateinit var status: TextView
    protected val accent = 0xFF7CF5D1.toInt()

    protected fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    protected fun glass(radius: Int, cols: IntArray = intArrayOf(0x55FFFFFF, 0x1FFFFFFF, 0x38FFFFFF)): GradientDrawable {
        val d = GradientDrawable(GradientDrawable.Orientation.TL_BR, cols)
        d.cornerRadius = dp(radius).toFloat()
        d.setStroke(dp(1), 0x77FFFFFF)
        return d
    }

    protected fun card(): LinearLayout {
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        l.background = glass(28)
        l.setPadding(dp(18), dp(16), dp(18), dp(16))
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.setMargins(0, 0, 0, dp(14))
        l.layoutParams = lp
        return l
    }

    protected fun label(text: String, size: Float, bold: Boolean, color: Int): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = size
        t.setTextColor(color)
        if (bold) t.typeface = Typeface.DEFAULT_BOLD
        return t
    }

    protected fun pill(text: String, primary: Boolean, action: () -> Unit = {}): TextView {
        val t = label(text, 16f, true, Color.WHITE)
        t.gravity = Gravity.CENTER
        t.setPadding(dp(16), dp(14), dp(16), dp(14))
        val normal = if (primary) glass(26, intArrayOf(0xCC2EE6C5.toInt(), 0x8800A3FF.toInt(), 0xAA2EE6C5.toInt())) else glass(26)
        val pressed = if (primary) glass(26, intArrayOf(0xFF2EE6C5.toInt(), 0xFF00A3FF.toInt(), 0xFF2EE6C5.toInt()))
            else glass(26, intArrayOf(0x99FFFFFF.toInt(), 0x55FFFFFF, 0x77FFFFFF))
        val sl = StateListDrawable()
        sl.addState(intArrayOf(android.R.attr.state_pressed), pressed)
        sl.addState(intArrayOf(), normal)
        t.background = sl
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.setMargins(0, dp(10), 0, 0)
        t.layoutParams = lp
        t.setOnClickListener { action() }
        return t
    }

    protected fun say(s: String) = runOnUiThread { status.text = s }

    protected fun fmt(n: Long): String = when {
        n < 1024 -> "$n B"
        n < 1048576 -> "%.1f KB".format(n / 1024.0)
        n < 1073741824 -> "%.1f MB".format(n / 1048576.0)
        else -> "%.2f GB".format(n / 1073741824.0)
    }
}
