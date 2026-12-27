package tw.retroplayer

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.database.Cursor
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MediaItem.ClippingConfiguration
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import java.util.Locale
import java.util.concurrent.Executor

 data class Song(
    val title: String,
    val artist: String,
    val uri: Uri,
    val duration: Long,
    val displayName: String,
    val startMs: Long = 0L,
    val endMs: Long? = null
)

class MainActivity : AppCompatActivity() {
    private val songs = mutableListOf<Song>()
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var player: MediaController? = null
    private var equalizer: Equalizer? = null
    private lateinit var status: TextView
    private lateinit var titleView: TextView
    private lateinit var artistView: TextView
    private lateinit var seek: SeekBar
    private lateinit var list: LinearLayout
    private lateinit var root: LinearLayout
    private var currentIndex = -1

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) scanMusic() else status.text = "需要允許音樂檔案存取權限，才能掃描本機歌曲。"
    }
    private val importPlaylist = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importM3u(uri)
    }
    private val importCue = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importCueSheet(uri)
    }
    private val exportPlaylist = registerForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        if (uri != null) exportM3u(uri)
    }
    private val audioSessionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val id = intent?.getIntExtra(PlaybackService.EXTRA_AUDIO_SESSION_ID, 0) ?: 0
            if (id > 0) attachEqualizer(id)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        ContextCompat.registerReceiver(this, audioSessionReceiver,
            IntentFilter(PlaybackService.ACTION_AUDIO_SESSION), ContextCompat.RECEIVER_NOT_EXPORTED)
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync()
        controllerFuture?.addListener({
            player = controllerFuture?.get()
            if (songs.isNotEmpty()) setQueue()
            status.text = "播放器已就緒 · 可匯入播放清單或掃描音樂"
        }, Executor { it.run() })
        requestAudioPermission()
    }

    private fun buildUi() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 18, 18, 18)
            setBackgroundColor(0xFF101820.toInt())
        }
        val header = TextView(this).apply {
            text = "◉ RETRO PLAYER   經典音樂播放器"
            textSize = 19f; setTextColor(0xFFB9E5FF.toInt()); gravity = Gravity.CENTER
            setPadding(4, 12, 4, 18)
        }
        root.addView(header)
        titleView = text("尚未選擇歌曲", 23f, 0xFFFFFFFF.toInt())
        artistView = text("請掃描本機音樂", 14f, 0xFF9CB4C7.toInt())
        root.addView(titleView); root.addView(artistView)
        seek = SeekBar(this).apply { max = 1000 }
        root.addView(seek)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, user: Boolean) {}
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {
                val duration = player?.duration ?: 0
                if (duration > 0) player?.seekTo(duration * (s?.progress ?: 0) / 1000)
            }
        })
        val controls = LinearLayout(this).apply { gravity = Gravity.CENTER }
        controls.addView(button("上一首") { playAt((currentIndex - 1).coerceAtLeast(0)) })
        controls.addView(button("播放 / 暫停") { player?.let { if (it.isPlaying) it.pause() else it.play() } })
        controls.addView(button("下一首") { playAt((currentIndex + 1).coerceAtMost(songs.lastIndex)) })
        root.addView(controls)
        root.addView(text("音量", 13f, 0xFFB9D1E2.toInt()))
        val volume = SeekBar(this).apply { max = 100; progress = 80 }
        volume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, user: Boolean) { player?.volume = p / 100f }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        root.addView(volume)

        val row1 = LinearLayout(this)
        row1.addView(button("掃描音樂") { requestAudioPermission() })
        row1.addView(button("隨機播放") { if (songs.isNotEmpty()) playAt((songs.indices).random()) })
        row1.addView(button("20 段 EQ") { showEqualizer() })
        root.addView(row1)
        val row2 = LinearLayout(this)
        row2.addView(button("匯入 M3U") { importPlaylist.launch(arrayOf("audio/x-mpegurl", "application/vnd.apple.mpegurl", "text/plain", "*/*")) })
        row2.addView(button("匯出 M3U") { exportPlaylist.launch("RetroPlaylist.m3u") })
        row2.addView(button("匯入 CUE") { importCue.launch(arrayOf("application/octet-stream", "text/plain", "*/*")) })
        root.addView(row2)

        status = text("正在準備播放器…", 12f, 0xFF8FC8E8.toInt())
        root.addView(status)
        val label = text("播放清單", 18f, 0xFFB9E5FF.toInt())
        label.setPadding(0, 16, 0, 8); root.addView(label)
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun text(value: String, size: Float, color: Int) = TextView(this).apply {
        text = value; textSize = size; setTextColor(color); setPadding(4, 5, 4, 5)
    }

    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label; textSize = 10f; setOnClickListener { action() }
    }

    private fun requestAudioPermission() {
        val p = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
                else Manifest.permission.READ_EXTERNAL_STORAGE
        if (ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED) scanMusic()
        else permission.launch(p)
    }

    private fun scanMusic() {
        songs.clear()
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.DISPLAY_NAME)
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val sort = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
        val cursor: Cursor? = contentResolver.query(collection, projection, selection, null, sort)
        cursor?.use {
            val titleCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val idCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val durationCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val nameCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            while (it.moveToNext()) {
                val id = it.getLong(idCol)
                songs.add(Song(it.getString(titleCol) ?: "未知曲目", it.getString(artistCol) ?: "未知演唱者",
                    Uri.withAppendedPath(collection, id.toString()), it.getLong(durationCol), it.getString(nameCol) ?: ""))
            }
        }
        renderSongs()
        status.text = "掃描完成：找到 ${songs.size} 首本機歌曲"
        if (songs.isNotEmpty()) setQueue()
    }

    private fun setQueue() {
        val items = songs.map { song ->
            val builder = MediaItem.Builder().setUri(song.uri).setMediaMetadata(
                MediaMetadata.Builder().setTitle(song.title).setArtist(song.artist).build())
            if (song.startMs > 0L || song.endMs != null) {
                val clipping = ClippingConfiguration.Builder().setStartPositionMs(song.startMs)
                song.endMs?.takeIf { it > song.startMs }?.let { clipping.setEndPositionMs(it) }
                builder.setClippingConfiguration(clipping.build())
            }
            builder.build()
        }
        player?.setMediaItems(items)
        player?.prepare()
    }

    private fun renderSongs() {
        list.removeAllViews()
        songs.forEachIndexed { index, song ->
            val row = TextView(this).apply {
                text = "%02d  %s\n      %s".format(index + 1, song.title, song.artist)
                textSize = 15f; setTextColor(0xFFE1EDF5.toInt()); setPadding(12, 12, 12, 12)
                setBackgroundColor(if (index % 2 == 0) 0xFF1B2A37.toInt() else 0xFF14212C.toInt())
                setOnClickListener { playAt(index) }
            }
            list.addView(row)
        }
    }

    private fun playAt(index: Int) {
        if (index !in songs.indices) return
        currentIndex = index
        player?.let { it.seekTo(index, 0); it.play() }
        titleView.text = songs[index].title
        artistView.text = songs[index].artist
        status.text = "正在播放 · ${index + 1}/${songs.size}"
    }

    private fun importM3u(uri: Uri) {
        val lines = runCatching { contentResolver.openInputStream(uri)?.bufferedReader()?.readLines().orEmpty() }
            .getOrElse { status.text = "讀取 M3U 失敗：${it.message}"; return }
        if (songs.isEmpty()) scanMusic()
        val resolved = lines.filter { it.isNotBlank() && !it.trim().startsWith("#") }.mapNotNull { raw ->
            val entry = raw.trim()
            songs.firstOrNull { it.uri.toString() == entry || it.displayName.equals(entry.substringAfterLast('/'), true) }
        }.distinctBy { it.uri }
        if (resolved.isEmpty()) {
            status.text = "M3U 已讀取，但沒有找到可對應的本機歌曲；請先掃描音樂。"
        } else {
            songs.clear(); songs.addAll(resolved); renderSongs(); setQueue()
            status.text = "M3U 匯入完成：${songs.size} 首歌曲"
        }
    }

    private fun exportM3u(uri: Uri) {
        val content = buildString {
            appendLine("#EXTM3U")
            songs.forEach { song ->
                appendLine("#EXTINF:${song.duration / 1000},${song.title} - ${song.artist}")
                appendLine(song.uri.toString())
            }
        }
        val ok = runCatching { contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(content) } }.isSuccess
        status.text = if (ok) "已匯出 M3U：${songs.size} 首歌曲" else "M3U 匯出失敗"
    }

    private fun importCueSheet(uri: Uri) {
        val cueText = runCatching { contentResolver.openInputStream(uri)?.bufferedReader()?.readText().orEmpty() }
            .getOrElse { status.text = "讀取 CUE 失敗：${it.message}"; return }
        if (songs.isEmpty()) scanMusic()
        val cueTracks = CueParser.parse(cueText)
        val mapped = cueTracks.mapNotNull { cue ->
            val baseName = cue.fileName.substringAfterLast('/').substringAfterLast('\\')
            val source = songs.firstOrNull { it.displayName.equals(baseName, true) }
            source?.copy(title = cue.title, artist = cue.performer, startMs = cue.startMs)
        }
        if (mapped.isEmpty()) {
            status.text = "CUE 解析到 ${cueTracks.size} 軌，但找不到對應的音訊檔；請先掃描音樂並確認 FILE 檔名。"
            return
        }
        val withEnds = mapped.mapIndexed { index, song ->
            val next = mapped.getOrNull(index + 1)
            if (next != null && next.uri == song.uri && next.startMs > song.startMs) song.copy(endMs = next.startMs)
            else song
        }
        songs.clear(); songs.addAll(withEnds); renderSongs(); setQueue()
        status.text = "CUE 匯入完成：${songs.size} 軌（以 75 frames/sec 計算索引）"
    }

    private fun attachEqualizer(sessionId: Int) {
        runCatching {
            equalizer?.release()
            equalizer = Equalizer(0, sessionId).apply { enabled = true }
        }.onFailure { status.text = "此裝置無法啟用系統等化器：${it.message}" }
    }

    private fun showEqualizer() {
        val eq = equalizer
        if (eq == null) {
            status.text = "等化器尚未就緒；請稍候，或先開始播放歌曲。"
            return
        }
        val range = eq.bandLevelRange
        val minLevel = range[0].toInt(); val maxLevel = range[1].toInt()
        val centers = (0 until eq.numberOfBands.toInt()).map { eq.getCenterFreq(it.toShort()).toInt() }
        val frequencies = (0 until 20).map { i -> (20.0 * Math.pow(1000.0, i / 19.0)).toInt() }
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(20, 8, 20, 8) }
        val scroll = ScrollView(this)
        val sliders = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        frequencies.forEachIndexed { index, hz ->
            val band = centers.indices.minByOrNull { kotlin.math.abs(centers[it] - hz) } ?: 0
            val current = eq.getBandLevel(band.toShort()).toInt()
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val label = TextView(this).apply {
                text = if (hz >= 1000) String.format(Locale.US, "%.1fk", hz / 1000f) else "${hz}Hz"
                setTextColor(0xFFE1EDF5.toInt()); textSize = 12f
            }
            row.addView(label, LinearLayout.LayoutParams(55, -2))
            val bar = SeekBar(this).apply {
                max = maxLevel - minLevel; progress = (current - minLevel).coerceIn(0, maxLevel - minLevel)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                        if (fromUser) runCatching { eq.setBandLevel(band.toShort(), (p + minLevel).toShort()) }
                    }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            }
            row.addView(bar, LinearLayout.LayoutParams(0, -2, 1f))
            sliders.addView(row)
        }
        scroll.addView(sliders)
        content.addView(scroll)
        AlertDialog.Builder(this).setTitle("20 段圖形等化器")
            .setMessage("依裝置提供的實際 EQ 頻段映射；部分頻段可能共用同一硬體頻帶。")
            .setView(content).setPositiveButton("完成", null)
            .setNeutralButton("重設", null).show().also { dialog ->
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                    runCatching { for (b in 0 until eq.numberOfBands.toInt()) eq.setBandLevel(b.toShort(), 0) }
                    dialog.dismiss(); showEqualizer()
                }
            }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(audioSessionReceiver) }
        equalizer?.release(); equalizer = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onDestroy()
    }
}
