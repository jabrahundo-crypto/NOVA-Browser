package com.novabrowser.android

import android.app.PictureInPictureParams
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import android.media.AudioManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import kotlin.math.abs

class PlayerActivity : AppCompatActivity() {
    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private var startX = 0f
    private var startY = 0f
    private var startPosition = 0L
    private var startBrightness = 0.5f
    private var startVolume = 0
    private var gestureMode = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val uri = intent.getStringExtra(EXTRA_URI)
        if (uri.isNullOrBlank()) {
            finish()
            return
        }
        val mimeType = intent.getStringExtra(EXTRA_MIME_TYPE).orEmpty()
        val headerPairs = intent.getStringArrayListExtra(EXTRA_HEADERS).orEmpty()
        val requestHeaders = LinkedHashMap<String, String>()
        var headerIndex = 0
        while (headerIndex + 1 < headerPairs.size) {
            requestHeaders[headerPairs[headerIndex]] = headerPairs[headerIndex + 1]
            headerIndex += 2
        }

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        playerView = PlayerView(this).apply {
            useController = true
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            setBackgroundColor(Color.BLACK)
        }
        root.addView(playerView, FrameLayout.LayoutParams(-1, -1))

        val back = TextView(this).apply {
            text = "‹"
            textSize = 30f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(14, 0, 14, 4)
            setOnClickListener { finish() }
        }
        root.addView(back, FrameLayout.LayoutParams(56, 56, Gravity.TOP or Gravity.START))

        val speed = TextView(this).apply {
            text = "1.0×"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setBackgroundColor(0x66000000)
            setPadding(16, 10, 16, 10)
            setOnClickListener { showSpeedMenu(this) }
        }
        root.addView(speed, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply { setMargins(0, 12, 14, 0) })
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }

        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setDefaultRequestProperties(requestHeaders)
        val dataSourceFactory = DefaultDataSource.Factory(this, httpFactory)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
            .also { exo ->
                playerView.player = exo
                val itemBuilder = MediaItem.Builder().setUri(uri)
                if (mimeType.isNotBlank() && mimeType != "video/*") {
                    itemBuilder.setMimeType(mimeType)
                }
                exo.setMediaItem(itemBuilder.build())
                exo.addListener(object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) {
                        Toast.makeText(
                            this@PlayerActivity,
                            "Cannot play this stream. It may require website access or use an unsupported format.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                })
                exo.prepare()
                exo.playWhenReady = true
            }
        supportActionBar?.hide()
        attachGestures()
    }

    private fun showSpeedMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
        speeds.forEachIndexed { index, speed -> popup.menu.add(0, index, index, "${speed}×") }
        popup.setOnMenuItemClickListener { item ->
            val selected = speeds[item.itemId]
            player?.setPlaybackSpeed(selected)
            (anchor as? TextView)?.text = "${selected}×"
            true
        }
        popup.show()
    }

    private fun attachGestures() {
        val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        playerView.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.x
                    startY = event.y
                    startPosition = player?.currentPosition ?: 0L
                    startBrightness = if (window.attributes.screenBrightness < 0f) 0.5f else window.attributes.screenBrightness
                    startVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                    gestureMode = 0
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.x - startX
                    val dy = event.y - startY
                    if (gestureMode == 0 && (abs(dx) > 24 || abs(dy) > 24)) {
                        gestureMode = if (abs(dx) > abs(dy)) 1 else if (startX < playerView.width / 2f) 2 else 3
                    }
                    when (gestureMode) {
                        1 -> {
                            val duration = (player?.duration ?: 0L).coerceAtLeast(1L)
                            val target = (startPosition + (dx / playerView.width * duration)).toLong().coerceIn(0L, duration)
                            player?.seekTo(target)
                        }
                        2 -> {
                            val brightness = (startBrightness - dy / playerView.height).coerceIn(0.05f, 1f)
                            val attributes = window.attributes
                            attributes.screenBrightness = brightness
                            window.attributes = attributes
                        }
                        3 -> {
                            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                            val value = (startVolume - dy / playerView.height * max).toInt().coerceIn(0, max)
                            audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)
                        }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (gestureMode != 0) {
                        val message = when (gestureMode) {
                            1 -> "Seeking"
                            2 -> "Brightness"
                            else -> "Volume"
                        }
                        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            false
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && player?.isPlaying == true) {
            try {
                enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
            } catch (_: Exception) { }
        }
    }

    override fun onDestroy() {
        playerView.player = null
        player?.release()
        player = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URI = "nova.video.uri"
        const val EXTRA_TITLE = "nova.video.title"
        const val EXTRA_MIME_TYPE = "nova.video.mime"
        const val EXTRA_HEADERS = "nova.video.headers"
    }
}
