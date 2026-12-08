package com.example.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState as MediaPlaybackState
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MadhuramApp
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground Service (mediaPlayback) enabling uninterrupted background playback,
 * lock screen / notification controls, and Bluetooth headset media button handling.
 */
class MusicPlaybackService : Service() {

    companion object {
        const val CHANNEL_ID = "madhuram_playback_channel"
        const val NOTIF_ID = 4091
        const val ACTION_SYNC = "com.example.madhuram.ACTION_SYNC"
        const val ACTION_PLAY_PAUSE = "com.example.madhuram.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "com.example.madhuram.ACTION_NEXT"
        const val ACTION_PREV = "com.example.madhuram.ACTION_PREV"
        const val ACTION_STOP = "com.example.madhuram.ACTION_STOP"
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var stateJob: Job? = null
    private lateinit var controller: PlaybackController
    private var mediaSession: MediaSession? = null
    private var noisyReceiverRegistered = false

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                controller.pause()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        controller = (application as MadhuramApp).playbackController
        createNotificationChannel()
        setupMediaSession()

        registerReceiver(noisyReceiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        noisyReceiverRegistered = true

        stateJob = serviceScope.launch {
            controller.state.collect { state ->
                updateMediaSession(state)
                if (state.currentSong != null) {
                    val notif = buildNotification(state)
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    nm.notify(NOTIF_ID, notif)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> controller.togglePlayPause()
            ACTION_NEXT -> controller.skipNext()
            ACTION_PREV -> controller.skipPrevious()
            ACTION_STOP -> {
                controller.pause()
                controller.setServiceRunning(false)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                // ACTION_SYNC or normal start
            }
        }

        val state = controller.state.value
        val notification = buildNotification(state)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
        controller.setServiceRunning(true)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        controller.setServiceRunning(false)
        if (noisyReceiverRegistered) {
            runCatching { unregisterReceiver(noisyReceiver) }
            noisyReceiverRegistered = false
        }
        mediaSession?.isActive = false
        mediaSession?.release()
        stateJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun setupMediaSession() {
        val pbController = this.controller
        mediaSession = MediaSession(this, "MadhuramMediaSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    if (!pbController.state.value.isPlaying) pbController.togglePlayPause()
                }

                override fun onPause() {
                    pbController.pause()
                }

                override fun onSkipToNext() {
                    pbController.skipNext()
                }

                override fun onSkipToPrevious() {
                    pbController.skipPrevious()
                }

                override fun onSeekTo(pos: Long) {
                    pbController.seekTo(pos)
                }

                override fun onStop() {
                    pbController.stopAndDismissService()
                }
            })
            isActive = true
        }
    }

    private fun updateMediaSession(state: PlaybackState) {
        val song = state.currentSong ?: return
        val maskPrivate = song.isPrivate && state.hidePrivateNotifTitle
        val title = if (maskPrivate) getString(R.string.notif_private_hidden_title) else song.title
        val artist = if (maskPrivate) getString(R.string.notif_private_hidden_artist) else song.artist

        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, state.durationMs)
            .build()

        val actions = MediaPlaybackState.ACTION_PLAY or
            MediaPlaybackState.ACTION_PAUSE or
            MediaPlaybackState.ACTION_PLAY_PAUSE or
            MediaPlaybackState.ACTION_SKIP_TO_NEXT or
            MediaPlaybackState.ACTION_SKIP_TO_PREVIOUS or
            MediaPlaybackState.ACTION_SEEK_TO or
            MediaPlaybackState.ACTION_STOP

        val pbState = MediaPlaybackState.Builder()
            .setActions(actions)
            .setState(
                if (state.isPlaying) MediaPlaybackState.STATE_PLAYING else MediaPlaybackState.STATE_PAUSED,
                state.positionMs,
                if (state.isPlaying) 1f else 0f
            )
            .build()

        mediaSession?.setMetadata(metadata)
        mediaSession?.setPlaybackState(pbState)
    }

    private fun buildNotification(state: PlaybackState): Notification {
        val song = state.currentSong
        val maskPrivate = song != null && song.isPrivate && state.hidePrivateNotifTitle
        val title = when {
            song == null -> getString(R.string.app_name)
            maskPrivate -> getString(R.string.notif_private_hidden_title)
            else -> song.title
        }
        val subtitle = when {
            song == null -> getString(R.string.app_tagline)
            maskPrivate -> getString(R.string.notif_private_hidden_artist)
            else -> "${song.artist} • ${controller.bluetoothRouter.state.value.summaryLabel}"
        }

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prevIntent = serviceActionIntent(ACTION_PREV, 1)
        val playPauseIntent = serviceActionIntent(ACTION_PLAY_PAUSE, 2)
        val nextIntent = serviceActionIntent(ACTION_NEXT, 3)
        val stopIntent = serviceActionIntent(ACTION_STOP, 4)

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setContentIntent(openAppIntent)
            .setOngoing(state.isPlaying)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(android.R.drawable.ic_media_previous, getString(R.string.action_previous), prevIntent)
            .addAction(
                if (state.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (state.isPlaying) getString(R.string.action_pause) else getString(R.string.action_play),
                playPauseIntent
            )
            .addAction(android.R.drawable.ic_media_next, getString(R.string.action_next), nextIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.action_close), stopIntent)

        return builder.build()
    }

    private fun serviceActionIntent(action: String, reqCode: Int): PendingIntent {
        val intent = Intent(this, MusicPlaybackService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }
}
