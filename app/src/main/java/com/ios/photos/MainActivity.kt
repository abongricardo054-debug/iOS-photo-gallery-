package com.ios.photos

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.text.SimpleDateFormat
import java.util.*
import kotlin.concurrent.thread

data class MediaItem(
    val uri: Uri,
    val name: String,
    val bucket: String,
    val date: Long,
    val video: Boolean
)

class MainActivity : Activity() {

    private lateinit var root: LinearLayout
    private var all = listOf<MediaItem>()
    private var shown = listOf<MediaItem>()
    private var tab = "Photos"
    private val cache = mutableMapOf<Uri, Bitmap>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.WHITE
        window.navigationBarColor = Color.WHITE
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
        }
        setContentView(root)

        if (hasPermission()) loadMedia() else requestPermission()
        showHome()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun hasPermission(): Boolean {
        val p = if (Build.VERSION.SDK_INT >= 33)
            Manifest.permission.READ_MEDIA_IMAGES
        else Manifest.permission.READ_EXTERNAL_STORAGE
        return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestPermission() {
        val p = when {
            Build.VERSION.SDK_INT >= 34 -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
            Build.VERSION.SDK_INT >= 33 -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO
            )
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        requestPermissions(p, 10)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        loadMedia()
        showHome()
    }

    private fun loadMedia() {
        val list = mutableListOf<MediaItem>()
        loadFrom(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false, list)
        loadFrom(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, list)
        all = list.sortedByDescending { it.date }
        shown = all
    }

    private fun loadFrom(uri: Uri, video: Boolean, out: MutableList<MediaItem>) {
        val cols = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_ADDED
        )
        try {
            contentResolver.query(uri, cols, null, null,
                MediaStore.MediaColumns.DATE_ADDED + " DESC")?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    out.add(
                        MediaItem(
                            Uri.withAppendedPath(uri, id.toString()),
                            c.getString(1) ?: "",
                            c.getString(2) ?: "Library",
                            c.getLong(3),
                            video
                        )
                    )
                }
            }
        } catch (e: Exception) { }
    }

    private fun title(text: String, size: Float = 34f): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(Color.BLACK)
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setPadding(dp(16), dp(18), dp(16), dp(4))
        }
    }

    private fun small(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = 15f
            setTextColor(Color.GRAY)
            setPadding(dp(16), 0, dp(16), dp(12))
        }
    }

    private fun showHome() {
        root.removeAllViews()

        val header = when (tab) {
            "Albums" -> "Albums"
            "Search" -> "Search"
            "For You" -> "For You"
            else -> "Library"
        }
        root.addView(title(header))

        if (tab == "Photos") {
            val fmt = SimpleDateFormat("d MMMM yyyy", Locale.getDefault())
            val dateText = if (all.isEmpty()) "No photos yet"
            else fmt.format(Date(all.first().date * 1000)) + "  •  " + all.size + " items"
            root.addView(small(dateText))
            root.addView(segmented())
        }

        val content = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        root.addView(content)

        when (tab) {
            "Albums" -> content.addView(albumList())
            "Search" -> content.addView(searchView())
            "For You" -> content.addView(forYouView())
            else -> content.addView(photoGrid(shown))
        }

        root.addView(bottomBar())

        if (!hasPermission()) {
            Toast.makeText(this, "Allow photo access to see your library", Toast.LENGTH_LONG).show()
        }
    }

    private fun segmented(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(16), 0, dp(16), dp(10))
        }
        listOf("Years", "Months", "All Photos").forEach { name ->
            val b = TextView(this).apply {
                text = name
                gravity = Gravity.CENTER
                textSize = 14f
                setPadding(0, dp(7), 0, dp(7))
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                if (name == "All Photos") {
                    setTextColor(Color.WHITE)
                    setBackgroundColor(Color.BLACK)
                } else {
                    setTextColor(Color.BLACK)
                    setBackgroundColor(Color.rgb(242, 242, 247))
                }
                setOnClickListener {
                    Toast.makeText(this@MainActivity, name, Toast.LENGTH_SHORT).show()
                }
            }
            bar.addView(b)
        }
        return bar
    }

    private fun photoGrid(items: List<MediaItem>): View {
        if (items.isEmpty()) {
            return TextView(this).apply {
                text = "No Photos or Videos"
                textSize = 20f
                gravity = Gravity.CENTER
                setTextColor(Color.GRAY)
            }
        }
        val grid = GridView(this).apply {
            numColumns = 3
            horizontalSpacing = dp(2)
            verticalSpacing = dp(2)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
        }
        grid.adapter = object : BaseAdapter() {
            override fun getCount() = items.size
            override fun getItem(p: Int) = items[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, old: View?, parent: ViewGroup): View {
                val frame = FrameLayout(this@MainActivity)
                val size = resources.displayMetrics.widthPixels / 3
                frame.layoutParams = AbsListView.LayoutParams(size, size)

                val img = ImageView(this@MainActivity).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setBackgroundColor(Color.rgb(242, 242, 247))
                    layoutParams = FrameLayout.LayoutParams(-1, -1)
                }
                frame.addView(img)
                loadThumb(items[p].uri, img)

                if (items[p].video) {
                    val play = TextView(this@MainActivity).apply {
                        text = "▶"
                        setTextColor(Color.WHITE)
                        textSize = 18f
                        setPadding(dp(8), dp(4), 0, 0)
                    }
                    frame.addView(play)
                }
                frame.setOnClickListener { openViewer(items, p) }
                return frame
            }
        }
        return grid
    }

    private fun loadThumb(uri: Uri, img: ImageView) {
        cache[uri]?.let { img.setImageBitmap(it); return }
        img.tag = uri
        thread {
            try {
                val bmp = if (Build.VERSION.SDK_INT >= 29) {
                    contentResolver.loadThumbnail(uri, Size(350, 350), null)
                } else {
                    val input = contentResolver.openInputStream(uri)
                    val full = BitmapFactory.decodeStream(input)
                    input?.close()
                    if (full == null) null else
                        Bitmap.createScaledBitmap(full, 350, 350, true)
                }
                if (bmp != null) {
                    cache[uri] = bmp
                    runOnUiThread { if (img.tag == uri) img.setImageBitmap(bmp) }
                }
            } catch (e: Exception) { }
        }
    }

    private fun albumList(): View {
        val groups = all.groupBy { it.bucket }.entries.sortedByDescending { it.value.size }
        val names = groups.map { it.key + "\n" + it.value.size + " items" }
        val list = ListView(this)
        list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, names)
        list.setOnItemClickListener { _, _, pos, _ ->
                        shown = groups[pos].value; tab = "Photos"; showHome()
        }
        return list
    }
            
    private fun searchView(): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val input = EditText(this).apply {
            hint = "Photos, albums, videos"
            setSingleLine(true)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setBackgroundColor(Color.rgb(242, 242, 247))
        }
        val results = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        results.addView(photoGrid(all))
        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {
                val q = s.toString().lowercase()
                val found = all.filter {
                    it.name.lowercase().contains(q) ||
                    it.bucket.lowercase().contains(q) ||
                    (q == "video" && it.video)
                }
                results.removeAllViews()
                results.addView(photoGrid(found))
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        box.addView(input)
        box.addView(results)
        return box
    }

    private fun forYouView(): View {
        val scroll = ScrollView(this)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(small("Featured Photos"))
        val featured = all.shuffled().take(10)
        featured.forEachIndexed { index, item ->
            val img = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = LinearLayout.LayoutParams(-1, dp(260)).apply {
                    setMargins(dp(16), dp(6), dp(16), dp(6))
                }
                setBackgroundColor(Color.rgb(242, 242, 247))
                setOnClickListener { openViewer(featured, index) }
            }
            loadThumb(item.uri, img)
            box.addView(img)
        }
        scroll.addView(box)
        return scroll
    }

    private fun bottomBar(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.rgb(249, 249, 249))
            setPadding(0, dp(6), 0, dp(8))
        }
        val tabs = listOf("▦" to "Photos", "♥" to "For You", "▤" to "Albums", "⌕" to "Search")
        tabs.forEach { (icon, name) ->
            val b = TextView(this).apply {
                text = icon + "\n" + name
                gravity = Gravity.CENTER
                textSize = 12f
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                setTextColor(if (tab == name) Color.rgb(0, 122, 255) else Color.GRAY)
                setOnClickListener {
                    tab = name
                    if (name == "Photos") shown = all
                    showHome()
                }
            }
            bar.addView(b)
        }
        return bar
    }

    private fun openViewer(items: List<MediaItem>, start: Int) {
        var index = start
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(10), dp(8), dp(10))
        }
        val back = TextView(this).apply {
            text = "‹"; textSize = 36f
            setTextColor(Color.rgb(0, 122, 255))
            setPadding(dp(10), 0, dp(20), 0)
            setOnClickListener { showHome() }
        }
        val date = TextView(this).apply {
            textSize = 16f; typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val share = TextView(this).apply {
            text = "Share"; textSize = 16f
            setTextColor(Color.rgb(0, 122, 255))
            setPadding(dp(10), 0, dp(10), 0)
        }
        top.addView(back); top.addView(date); top.addView(share)
        page.addView(top)

        val holder = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
            setBackgroundColor(Color.BLACK)
        }
        page.addView(holder)

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(16))
        }
        val prev = Button(this).apply { text = "‹ Previous" }
        val next = Button(this).apply { text = "Next ›" }
        controls.addView(prev); controls.addView(next)
        page.addView(controls)

        fun render() {
            val item = items[index]
            val fmt = SimpleDateFormat("d MMMM yyyy", Locale.getDefault())
            date.text = fmt.format(Date(item.date * 1000))
            holder.removeAllViews()
            if (item.video) {
                val video = VideoView(this)
                video.layoutParams = FrameLayout.LayoutParams(-1, -1, Gravity.CENTER)
                video.setVideoURI(item.uri)
                video.setMediaController(MediaController(this).apply { setAnchorView(video) })
                holder.addView(video)
                video.setOnPreparedListener { it.start() }
            } else {
                val img = ImageView(this).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    layoutParams = FrameLayout.LayoutParams(-1, -1)
                }
                holder.addView(img)
                thread {
                    try {
                        val input = contentResolver.openInputStream(item.uri)
                        val bmp = BitmapFactory.decodeStream(input)
                        input?.close()
                        runOnUiThread { img.setImageBitmap(bmp) }
                    } catch (e: Exception) { }
                }
            }
            share.setOnClickListener {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = if (item.video) "video/*" else "image/*"
                    putExtra(Intent.EXTRA_STREAM, item.uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(send, "Share"))
            }
        }
        prev.setOnClickListener { if (index > 0) { index--; render() } }
        next.setOnClickListener { if (index < items.size - 1) { index++; render() } }

        root.removeAllViews()
        root.addView(page, LinearLayout.LayoutParams(-1, -1))
        render()
    }

    override fun onBackPressed() {
        if (root.childCount == 1) showHome() else super.onBackPressed()
    }
}
        
                
