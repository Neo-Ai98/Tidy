package com.tidy.cleaner

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

class Launcher : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val f = File(filesDir, "crash.txt")
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val sw = StringWriter()
                e.printStackTrace(PrintWriter(sw))
                f.writeText(sw.toString())
            } catch (x: Exception) { }
            prev?.uncaughtException(t, e)
        }
        if (f.exists()) {
            val col = LinearLayout(this)
            col.orientation = LinearLayout.VERTICAL
            col.setPadding(32, 120, 32, 32)
            val b = Button(this)
            b.text = "Clear and try again"
            b.setOnClickListener {
                f.delete()
                startMain()
            }
            val msg = TextView(this)
            msg.text = "Tidy crashed last time. Send this text to Claude:\n\n" + f.readText()
            msg.setTextIsSelectable(true)
            msg.textSize = 12f
            col.addView(b)
            col.addView(msg)
            val sv = ScrollView(this)
            sv.addView(col)
            setContentView(sv)
        } else {
            startMain()
        }
    }

    private fun startMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
