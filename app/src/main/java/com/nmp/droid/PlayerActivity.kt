package com.nmp.droid

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.common.util.concurrent.MoreExecutors
import com.nmp.droid.data.MediaEntry
import com.nmp.droid.data.PlaylistStore
import com.nmp.droid.databinding.ActivityPlayerBinding
import com.nmp.droid.databinding.SheetQueueBinding
import com.nmp.droid.ui.QueueSheetAdapter
import java.util.concurrent.Future

@OptIn(UnstableApi::class)
class PlayerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPlayerBinding
    private var controller: MediaController? = null
    private var controllerFuture: Future<MediaController>? = null
    private lateinit var audioManager: AudioManager
    private var maxVolume = 1

    private var savedSpeed = 1f
    private var boostSpeed = false
    private var savedSubtitleUri: String? = null

    private var volumeFraction = 0f
    private var brightnessAnchor = 0.5f
    private var pendingSeekTargetMs = 0L

    private val gestureTracker = GestureTracker()

    private val speedButton: TextView
        get() = binding.playerView.findViewById(R.id.speed_button)
    private val loopButton: ImageButton
        get() = binding.playerView.findViewById(R.id.loop_button)
    private val queueButton: ImageButton
        get() = binding.playerView.findViewById(R.id.queue_button)
    private val subtitleButton: ImageButton
        get() = binding.playerView.findViewById(R.id.subtitle_button)

    companion object {
        const val EXTRA_START_INDEX = "start_index"
        val SPEED_STEPS = floatArrayOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f)
        const val DOUBLE_TAP_SEEK_MS = 10_000L

        private val SUBTITLE_MIMES = arrayOf(
            "text/*",
            "application/x-subrip",
            "application/ttml+xml"
        )
    }

    private val openSubtitleLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                takeReadPermission(uri)
                savedSubtitleUri = uri.toString()
                PlaylistStore.saveSubtitle(this, savedSubtitleUri)
                rebuildCurrentItemWithSubtitles()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPlayerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        savedSubtitleUri = PlaylistStore.load(this).subtitleUri

        binding.playerView.controllerHideOnTouch = false
        binding.playerView.gestureHandler = { event -> handleGesture(event) }
        binding.osdText.visibility = View.INVISIBLE

        speedButton.setOnClickListener { cycleSpeed() }
        loopButton.setOnClickListener { cycleLoopMode() }
        queueButton.setOnClickListener { showQueueSheet() }
        subtitleButton.setOnClickListener { openSubtitleLauncher.launch(SUBTITLE_MIMES) }

        connectController(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!intent.hasExtra(EXTRA_START_INDEX)) return
        val player = controller
        if (player != null && player.mediaItemCount > 0) {
            val index = intent.getIntExtra(EXTRA_START_INDEX, 0)
                .coerceIn(0, player.mediaItemCount - 1)
            player.seekTo(index, 0L)
            player.play()
        } else {
            connectController(intent)
        }
    }

    private fun takeReadPermission(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
        }
    }

    private fun connectController(intent: Intent) {
        if (controllerFuture != null) return
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        controllerFuture = future
        future.addListener({
            try {
                controller = future.get()
                onControllerReady(intent)
            } catch (_: Exception) {
                finish()
            }
        }, MoreExecutors.directExecutor())
    }

    private fun onControllerReady(intent: Intent) {
        val player = controller ?: return
        binding.playerView.player = player
        player.addListener(playerListener)

        if (intent.hasExtra(EXTRA_START_INDEX) && player.mediaItemCount == 0) {
            val snapshot = PlaylistStore.load(this)
            if (snapshot.items.isNotEmpty()) {
                val startIndex = intent.getIntExtra(EXTRA_START_INDEX, 0)
                    .coerceIn(0, snapshot.items.size - 1)
                player.setMediaItems(
                    snapshot.items.mapIndexed { i, entry ->
                        buildMediaItem(entry, if (i == startIndex) snapshot.subtitleUri else null)
                    },
                    startIndex,
                    snapshot.positionMs
                )
                player.prepare()
                player.play()
            }
        }
        updateSpeedLabel()
        updateLoopLabel()
        player.currentMediaItem?.let { showTitleOsd(it) }
    }

    private fun buildMediaItem(entry: MediaEntry, subtitleUri: String?): MediaItem {
        val builder = MediaItem.Builder()
            .setUri(entry.uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(entry.title)
                    .setArtist(getString(R.string.app_name))
                    .build()
            )
        if (subtitleUri != null) {
            builder.setSubtitleConfigurations(
                listOf(
                    MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitleUri))
                        .setMimeType(guessSubtitleMime(subtitleUri))
                        .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                        .build()
                )
            )
        }
        return builder.build()
    }

    private fun guessSubtitleMime(uri: String): String {
        return when (uri.substringAfterLast('.', "").lowercase()) {
            "srt" -> MimeTypes.APPLICATION_SUBRIP
            "vtt" -> MimeTypes.TEXT_VTT
            "ssa", "ass" -> MimeTypes.TEXT_SSA
            "ttml", "xml", "dfxp" -> MimeTypes.APPLICATION_TTML
            else -> MimeTypes.APPLICATION_SUBRIP
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (mediaItem != null) showTitleOsd(mediaItem)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED && controller != null) {
                PlaylistStore.saveSubtitle(this@PlayerActivity, null)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun handleGesture(event: MotionEvent): Boolean {
        val player = controller ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN ->
                gestureTracker.onDown(event, binding.playerView.width, binding.playerView.height)

            MotionEvent.ACTION_MOVE -> {
                if (gestureTracker.onMove(event) { mode, delta -> applyDrag(player, mode, delta) }) {
                    return true
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val wasDrag = gestureTracker.onUp { targetMs ->
                    val duration = player.duration
                    player.seekTo(targetMs.coerceIn(0L, if (duration > 0) duration else targetMs))
                }
                if (boostSpeed) {
                    boostSpeed = false
                    player.playbackParameters = player.playbackParameters.withSpeed(savedSpeed)
                    showOsd(getString(R.string.speed_format, savedSpeed))
                }
                if (wasDrag) return true
            }
        }
        gestureDetector.onTouchEvent(event)
        return true
    }

    private val gestureDetector = GestureDetector(this, object :
        GestureDetector.SimpleOnGestureListener() {

        override fun onDown(e: MotionEvent): Boolean = true

        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            if (binding.playerView.isControllerFullyVisible) {
                binding.playerView.hideController()
            } else {
                binding.playerView.showController()
            }
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            val player = controller ?: return true
            val seekMs = if (e.x < binding.playerView.width / 2f) {
                -DOUBLE_TAP_SEEK_MS
            } else {
                DOUBLE_TAP_SEEK_MS
            }
            val target = (player.currentPosition + seekMs)
                .coerceIn(0L, player.duration.coerceAtLeast(0L))
            player.seekTo(target)
            showOsd(
                getString(
                    R.string.seek_osd,
                    if (seekMs > 0) "+" else "\u2212",
                    formatTime(target)
                )
            )
            return true
        }

        override fun onLongPress(e: MotionEvent) {
            val player = controller ?: return
            if (!boostSpeed) {
                boostSpeed = true
                savedSpeed = player.playbackParameters.speed
                player.playbackParameters = player.playbackParameters.withSpeed(2f)
                showOsd(getString(R.string.speed_boost))
            }
        }
    })

    private enum class DragMode { NONE, SEEK, BRIGHTNESS, VOLUME }

    private inner class GestureTracker {
        private var downX = 0f
        private var downY = 0f
        private var width = 1
        private var height = 1
        private var mode = DragMode.NONE
        var seekStartMs = 0L

        fun onDown(event: MotionEvent, w: Int, h: Int) {
            downX = event.x
            downY = event.y
            width = w.coerceAtLeast(1)
            height = h.coerceAtLeast(1)
            mode = DragMode.NONE
            seekStartMs = controller?.currentPosition ?: 0L
            pendingSeekTargetMs = seekStartMs
            volumeFraction = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() /
                maxVolume.coerceAtLeast(1)
            brightnessAnchor = window.attributes.screenBrightness
                .takeIf { it >= 0f } ?: 0.5f
        }

        fun onMove(event: MotionEvent, apply: (DragMode, Float) -> Unit): Boolean {
            val dx = event.x - downX
            val dy = event.y - downY
            if (mode == DragMode.NONE) {
                val slop = resources.displayMetrics.density * 24f
                if (Math.abs(dx) < slop && Math.abs(dy) < slop) return false
                mode = if (Math.abs(dy) > Math.abs(dx)) {
                    if (downX < width / 2f) DragMode.BRIGHTNESS else DragMode.VOLUME
                } else {
                    DragMode.SEEK
                }
                seekStartMs = controller?.currentPosition ?: 0L
                pendingSeekTargetMs = seekStartMs
            }
            apply(mode, if (mode == DragMode.SEEK) dx else dy)
            return true
        }

        fun onUp(commitSeek: (Long) -> Unit): Boolean {
            val wasDrag = mode != DragMode.NONE
            if (mode == DragMode.SEEK) commitSeek(pendingSeekTargetMs)
            mode = DragMode.NONE
            return wasDrag
        }
    }

    private fun applyDrag(player: Player, mode: DragMode, delta: Float) {
        when (mode) {
            DragMode.SEEK -> {
                val duration = player.duration
                if (duration <= 0) return
                val msPerPx = duration.toFloat() / binding.playerView.width.coerceAtLeast(1)
                pendingSeekTargetMs = (gestureTracker.seekStartMs + (delta * msPerPx).toLong())
                    .coerceIn(0L, duration)
                showOsd(
                    formatTime(pendingSeekTargetMs) + " / " + formatTime(duration)
                )
            }

            DragMode.BRIGHTNESS -> {
                val fraction = (brightnessAnchor + delta / (binding.playerView.height * 1.2f))
                    .coerceIn(0.01f, 1f)
                val params = window.attributes
                params.screenBrightness = fraction
                window.attributes = params
                brightnessAnchor = fraction
                showOsd(getString(R.string.brightness_osd, (fraction * 100).toInt()))
            }

            DragMode.VOLUME -> {
                volumeFraction = (volumeFraction - delta / (binding.playerView.height * 1.2f))
                    .coerceIn(0f, 1f)
                val target = Math.round(volumeFraction * maxVolume)
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                showOsd(getString(R.string.volume_osd, (volumeFraction * 100).toInt()))
            }

            DragMode.NONE -> Unit
        }
    }

    private fun cycleSpeed() {
        val player = controller ?: return
        val current = SPEED_STEPS.indexOfFirst {
            Math.abs(it - player.playbackParameters.speed) < 0.01f
        }
        val next = SPEED_STEPS[(current + 1).mod(SPEED_STEPS.size)]
        player.playbackParameters = player.playbackParameters.withSpeed(next)
        updateSpeedLabel()
        showOsd(getString(R.string.speed_format, next))
    }

    private fun updateSpeedLabel() {
        val speed = controller?.playbackParameters?.speed ?: 1f
        speedButton.text = getString(R.string.speed_format, speed)
    }

    private fun cycleLoopMode() {
        val player = controller ?: return
        val next = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        player.repeatMode = next
        updateLoopLabel()
        showOsd(
            getString(
                when (next) {
                    Player.REPEAT_MODE_ALL -> R.string.loop_all
                    Player.REPEAT_MODE_ONE -> R.string.loop_one
                    else -> R.string.loop_off
                }
            )
        )
    }

    private fun updateLoopLabel() {
        val player = controller ?: return
        loopButton.setImageResource(
            when (player.repeatMode) {
                Player.REPEAT_MODE_ALL -> R.drawable.ic_repeat_all
                Player.REPEAT_MODE_ONE -> R.drawable.ic_repeat_one
                else -> R.drawable.ic_repeat_off
            }
        )
    }

    private fun showTitleOsd(mediaItem: MediaItem) {
        showOsd(mediaItem.mediaMetadata.title?.toString().orEmpty())
    }

    private fun showOsd(text: String) {
        if (text.isBlank()) return
        binding.osdText.text = text
        binding.osdText.animate().cancel()
        binding.osdText.visibility = View.VISIBLE
        binding.osdText.alpha = 1f
        binding.osdText.animate()
            .alpha(0f)
            .setStartDelay(1200L)
            .setDuration(300L)
            .setListener(object : AnimatorListenerAdapter() {
                private var cancelled = false

                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }

                override fun onAnimationEnd(animation: Animator) {
                    if (!cancelled) binding.osdText.visibility = View.INVISIBLE
                }
            })
            .start()
    }

    private fun rebuildCurrentItemWithSubtitles() {
        val player = controller ?: return
        val index = player.currentMediaItemIndex
        val snapshot = PlaylistStore.load(this)
        val entry = snapshot.items.getOrNull(index) ?: return
        val item = buildMediaItem(entry, savedSubtitleUri)
        val position = player.currentPosition
        player.setMediaItem(item, position)
        player.prepare()
        player.play()
        showOsd(getString(R.string.subtitle_loaded))
    }

    private fun snapshotFromPlayer(player: Player): List<MediaEntry> {
        return (0 until player.mediaItemCount).mapNotNull { i ->
            val uri = player.getMediaItemAt(i).localConfiguration?.uri?.toString()
                ?: return@mapNotNull null
            MediaEntry(
                uri = uri,
                title = player.getMediaItemAt(i).mediaMetadata.title?.toString()
                    ?: MediaEntry.titleFromUri(uri),
                durationMs = 0L,
                isVideo = true
            )
        }
    }

    private fun showQueueSheet() {
        val player = controller ?: return
        val items = snapshotFromPlayer(player)
        if (items.isEmpty()) return
        val dialog = BottomSheetDialog(this)
        val sheetBinding = SheetQueueBinding.inflate(layoutInflater)
        dialog.setContentView(sheetBinding.root)

        val adapter = QueueSheetAdapter { position ->
            player.seekTo(position, 0L)
            player.play()
            dialog.dismiss()
        }
        sheetBinding.queueSheetRecycler.layoutManager = LinearLayoutManager(this)
        sheetBinding.queueSheetRecycler.adapter = adapter
        adapter.submit(items, player.currentMediaItemIndex)
        dialog.show()
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val insetsController = WindowInsetsControllerCompat(window, window.decorView)
        insetsController.hide(WindowInsetsCompat.Type.systemBars())
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    override fun onStop() {
        val player = controller
        if (player != null && player.mediaItemCount > 0) {
            val items = snapshotFromPlayer(player)
            if (items.isNotEmpty()) {
                PlaylistStore.save(
                    this,
                    items,
                    player.currentMediaItemIndex,
                    player.currentPosition,
                    savedSubtitleUri
                )
            }
        }
        super.onStop()
    }

    override fun onDestroy() {
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
        super.onDestroy()
    }

    private fun formatTime(ms: Long): String {
        val totalSeconds = ms / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) String.format("%d:%02d:%02d", hours, minutes, seconds)
        else String.format("%02d:%02d", minutes, seconds)
    }
}
