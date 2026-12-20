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

class MainActivity : UiBase() {
    private lateinit var list: LinearLayout
    private val boxes = ArrayList<Pair<CheckBox, Item>>()
    private val queue = ArrayList<Uri>()
    private val pool = Executors.newFixedThreadPool(3)
    private var deleted = 0
    private var batchSize = 0
    private var limited = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        val frame = FrameLayout(this)
        frame.addView(Bg(this), FrameLayout.LayoutParams(-1, -1))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(18), dp(24), dp(18), dp(40))

        val title = label("Tidy", 40f, true, Color.WHITE)
        title.setPadding(dp(4), 0, 0, dp(14))
        col.addView(title)

        val sc = card()
        status = label("Clean cache and remove duplicate photos, videos and files.", 16f, false, Color.WHITE)
        sc.addView(status)
        col.addView(sc)

        val cc = card()
        cc.addView(label("Cache", 20f, true, Color.WHITE))
        cc.addView(label("Asks Android to free cached data from every app, then shows the real space freed.", 14f, false, 0xB3FFFFFF.toInt()))
        cc.addView(pill("Deep clean cache", true) { deepClean() })
        cc.addView(pill("Open Xiaomi cleaner", false) { openXiaomi() })
        col.addView(cc)

        val dc = card()
        dc.addView(label("Duplicates", 20f, true, Color.WHITE))
        dc.addView(label("Exact copies are found by content, not by name.", 14f, false, 0xB3FFFFFF.toInt()))
        dc.addView(pill("Scan photos and videos", true) { scanMedia() })
        dc.addView(pill("Scan Downloads and Documents", false) { scanFiles() })
        col.addView(dc)

        list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        col.addView(list)

        val sv = ScrollView(this)
        sv.isVerticalScrollBarEnabled = false
        sv.clipToPadding = false
        sv.addView(col)
        frame.addView(sv, FrameLayout.LayoutParams(-1, -1))
        if (Build.VERSION.SDK_INT >= 30) {
            frame.setOnApplyWindowInsetsListener { _, ins ->
                val s = ins.getInsets(WindowInsets.Type.systemBars())
                sv.setPadding(0, s.top, 0, s.bottom)
                ins
            }
        }
        setContentView(frame)
    }

    // ---------- cache ----------
    private fun freeBytes(): Long = StatFs(Environment.getDataDirectory().path).availableBytes

    private fun clearOwn(): Long {
        var n = 0L
        for (d in listOfNotNull(cacheDir, codeCacheDir, externalCacheDir)) {
            d.walkBottomUp().forEach {
                if (it != d) {
                    if (it.isFile) n += it.length()
                    it.delete()
                }
            }
        }
        return n
    }

    private fun deepClean() {
        say("Cleaning cache. This can take up to a minute...")
        Thread {
            val before = freeBytes()
            val own = clearOwn()
            val f = File(filesDir, "tidy_fill.tmp")
            try {
                val sm = getSystemService(Context.STORAGE_SERVICE) as StorageManager
                val want = sm.getAllocatableBytes(StorageManager.UUID_DEFAULT)
                FileOutputStream(f).use { out -> sm.allocateBytes(out.fd, want) }
            } catch (e: Exception) {
            } finally {
                f.delete()
            }
            val after = freeBytes()
            val gained = (after - before).coerceAtLeast(0L)
            var msg = "Free space: ${fmt(before)} before, ${fmt(after)} after. Freed ${fmt(gained)}."
            if (gained <= own + 1048576L) {
                msg += " Android did not release other apps cache on this phone. Tap Open Xiaomi cleaner to finish the job."
            }
            say(msg)
        }.start()
    }

    private fun tryStart(i: Intent): Boolean = try { startActivity(i); true } catch (e: Exception) { false }

    private fun openXiaomi() {
        val a = Intent("miui.intent.action.GARBAGE_CLEANUP")
        a.setPackage("com.miui.securitycenter")
        if (tryStart(a)) return
        if (tryStart(Intent("miui.intent.action.GARBAGE_CLEANUP"))) return
        if (!tryStart(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))) tryStart(Intent(Settings.ACTION_SETTINGS))
    }

    // ---------- scanning ----------
    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        if (res.any { it == PackageManager.PERMISSION_GRANTED }) {
            if (code == 1) scanMedia()
            if (code == 2) scanFiles()
        } else say("Permission denied. Allow access in Settings, Apps, Tidy, Permissions.")
    }

    private fun scanMedia() {
        val full: Boolean
        if (Build.VERSION.SDK_INT >= 33) {
            full = granted(Manifest.permission.READ_MEDIA_IMAGES) && granted(Manifest.permission.READ_MEDIA_VIDEO)
            limited = Build.VERSION.SDK_INT >= 34 && granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        } else {
            full = granted(Manifest.permission.READ_EXTERNAL_STORAGE)
            limited = false
        }
        if (!full && !limited) {
            val req = when {
                Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
                else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            requestPermissions(req, 1)
            return
        }
        if (full) limited = false
        say("Reading your library...")
        Thread {
            val items = ArrayList<Item>()
            val bases = listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            for (base in bases) {
                val cols = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE)
                contentResolver.query(base, cols, null, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        items.add(Item(c.getString(1) ?: "file", c.getLong(2), ContentUris.withAppendedId(base, c.getLong(0)), null))
                    }
                }
            }
            findDupes(items)
        }.start()
    }

    private fun scanFiles() {
        limited = false
        if (Build.VERSION.SDK_INT >= 30) {
            if (!Environment.isExternalStorageManager()) {
                say("Turn on All files access for Tidy, come back, and tap scan again.")
                if (!tryStart(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))) {
                    tryStart(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
                return
            }
        } else if (!granted(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
            requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE), 2)
            return
        }
        say("Reading files...")
        Thread {
            val root = Environment.getExternalStorageDirectory()
            val items = ArrayList<Item>()
            for (d in listOf("Download", "Documents")) {
                File(root, d).walkTopDown().filter { it.isFile }.forEach { items.add(Item(it.name, it.length(), null, it)) }
            }
            findDupes(items)
        }.start()
    }

    private fun hash(i: Item): String? = try {
        val md = MessageDigest.getInstance("SHA-256")
        val ins = if (i.uri != null) contentResolver.openInputStream(i.uri) else i.file!!.inputStream()
        ins?.use { s ->
            val buf = ByteArray(65536)
            var n: Int
            while (s.read(buf).also { n = it } > 0) md.update(buf, 0, n)
        }
        md.digest().joinToString("") { "%02x".format(it) }
    } catch (e: Exception) { null }

    private fun findDupes(items: List<Item>) {
        val sameSize = items.filter { it.size > 0 }.groupBy { it.size }.values.filter { it.size > 1 }
        val found = ArrayList<List<Item>>()
        var done = 0
        for (g in sameSize) {
            found.addAll(g.groupBy { hash(it) }.filterKeys { it != null }.values.filter { it.size > 1 })
            done++
            if (done % 20 == 0) say("Compared $done of ${sameSize.size} groups...")
        }
        found.sortByDescending { it[0].size * (it.size - 1) }
        runOnUiThread { show(found, items.size) }
    }

    // ---------- results ----------
    private fun thumb(item: Item): ImageView {
        val iv = ImageView(this)
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        val bg = GradientDrawable()
        bg.cornerRadius = dp(12).toFloat()
        bg.setColor(0x22FFFFFF)
        iv.background = bg
        iv.outlineProvider = ViewOutlineProvider.BACKGROUND
        iv.clipToOutline = true
        iv.layoutParams = LinearLayout.LayoutParams(dp(54), dp(54))
        val u = item.uri
        if (u != null && Build.VERSION.SDK_INT >= 29) {
            pool.execute {
                try {
                    val bm = contentResolver.loadThumbnail(u, Size(160, 160), null)
                    runOnUiThread { iv.setImageBitmap(bm) }
                } catch (e: Exception) { }
            }
        }
        return iv
    }

    private fun show(groups: List<List<Item>>, total: Int) {
        list.removeAllViews()
        boxes.clear()
        if (groups.isEmpty()) {
            status.text = "No duplicates found in $total files."
            return
        }
        val extras = groups.flatMap { it.drop(1) }
        val waste = extras.sumOf { it.size }
        var msg = "${groups.size} sets of duplicates. ${fmt(waste)} can be freed. The first copy in each set is always kept."
        if (limited) msg += " Limited photo access: allow all photos in Tidy permissions to scan everything."
        status.text = msg

        val ac = card()
        var armed = false
        val rm = pill("Remove all duplicates (${extras.size})", true)
        rm.setOnClickListener {
            if (!armed) {
                armed = true
                rm.text = "Tap again to delete ${extras.size} copies"
            } else deleteItems(extras)
        }
        ac.addView(rm)
        ac.addView(pill("Delete only ticked copies", false) { deleteItems(boxes.filter { it.first.isChecked }.map { it.second }) })
        list.addView(ac)

        for (g in groups.take(100)) {
            val gc = card()
            gc.addView(label("${g.size} copies, ${fmt(g[0].size)} each", 16f, true, Color.WHITE))
            g.forEachIndexed { idx, item ->
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                row.setPadding(0, dp(8), 0, 0)
                row.addView(thumb(item))
                val lp = LinearLayout.LayoutParams(0, -2, 1f)
                lp.setMargins(dp(12), 0, 0, 0)
                if (idx == 0) {
                    val k = label("Keep: ${item.name}", 14f, true, accent)
                    k.layoutParams = lp
                    row.addView(k)
                } else {
                    val cb = CheckBox(this)
                    cb.text = item.name
                    cb.setTextColor(Color.WHITE)
                    cb.textSize = 14f
                    cb.buttonTintList = ColorStateList.valueOf(accent)
                    cb.layoutParams = lp
                    boxes.add(Pair(cb, item))
                    row.addView(cb)
                }
                gc.addView(row)
            }
            list.addView(gc)
        }
        if (groups.size > 100) {
            list.addView(label("Showing the 100 biggest sets. Remove all duplicates still covers every set.", 13f, false, 0xB3FFFFFF.toInt()))
        }
    }

    // ---------- deleting ----------
    private fun deleteItems(sel: List<Item>) {
        if (sel.isEmpty()) {
            say("Nothing selected.")
            return
        }
        deleted = 0
        sel.mapNotNull { it.file }.forEach { if (it.delete()) deleted++ }
        val uris = sel.mapNotNull { it.uri }
        if (uris.isEmpty()) {
            say("Deleted $deleted files. Scan again to refresh.")
            return
        }
        if (Build.VERSION.SDK_INT >= 30) {
            queue.clear()
            queue.addAll(uris)
            nextBatch()
        } else {
            uris.forEach { try { if (contentResolver.delete(it, null, null) > 0) deleted++ } catch (e: Exception) { } }
            say("Deleted $deleted files. Scan again to refresh.")
        }
    }

    private fun nextBatch() {
        if (queue.isEmpty()) {
            say("Done. Deleted $deleted files. Scan again to refresh.")
            return
        }
        val n = minOf(300, queue.size)
        val batch = ArrayList<Uri>(queue.subList(0, n))
        queue.subList(0, n).clear()
        batchSize = n
        val pi = MediaStore.createDeleteRequest(contentResolver, batch)
        startIntentSenderForResult(pi.intentSender, 7, null, 0, 0, 0)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 7) {
            if (resultCode == RESULT_OK) {
                deleted += batchSize
                nextBatch()
            } else {
                queue.clear()
                say("Cancelled. Deleted $deleted files so far.")
            }
        }
    }
}
