package com.thedailyanswer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder

class DevotionalAudioService : Service() {

  companion object {
    const val CHANNEL_ID = "devotional_audio_playback"
    const val NOTIFICATION_ID = 4102

    const val ACTION_SHOW = "com.thedailyanswer.action.AUDIO_SHOW"
    const val ACTION_TOGGLE_PLAY_PAUSE = "com.thedailyanswer.action.AUDIO_TOGGLE"
    const val ACTION_STOP = "com.thedailyanswer.action.AUDIO_STOP"

    const val EXTRA_TITLE = "title"
    const val EXTRA_ARTIST = "artist"
    const val EXTRA_IS_PLAYING = "isPlaying"

    @Volatile
    var isRunning: Boolean = false
  }

  private var mediaSession: MediaSession? = null
  private var currentTitle: String = "Daily Answer Audio"
  private var currentArtist: String = "The Daily Answer"
  private var currentIsPlaying: Boolean = true
  private var artworkBitmap: Bitmap? = null

  override fun onCreate() {
    super.onCreate()
    isRunning = true
    createNotificationChannel()
    artworkBitmap = loadAppIconBitmap()
    setupMediaSession()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_SHOW -> {
        currentTitle = intent.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() }
          ?: "Daily Answer Audio"
        currentArtist = intent.getStringExtra(EXTRA_ARTIST)?.takeIf { it.isNotBlank() }
          ?: "The Daily Answer"
        currentIsPlaying = intent.getBooleanExtra(EXTRA_IS_PLAYING, true)
        updateMediaSessionAndForeground()
      }

      ACTION_TOGGLE_PLAY_PAUSE -> {
        val nextAction = if (currentIsPlaying) "pause" else "play"
        currentIsPlaying = !currentIsPlaying
        updateMediaSessionAndForeground()
        DevotionalAudioModule.emitAction(nextAction)
      }

      ACTION_STOP -> {
        DevotionalAudioModule.emitAction("stop")
        stopForegroundAndSelf()
      }

      else -> {
        // Fallback so startForeground is always honored if restarted
        updateMediaSessionAndForeground()
      }
    }

    return START_NOT_STICKY
  }

  override fun onTaskRemoved(rootIntent: Intent?) {
    super.onTaskRemoved(rootIntent)
    DevotionalAudioModule.emitAction("stop")
    stopForegroundAndSelf()
  }

  override fun onDestroy() {
    isRunning = false
    mediaSession?.isActive = false
    mediaSession?.release()
    mediaSession = null
    super.onDestroy()
  }

  private fun setupMediaSession() {
    val session = MediaSession(this, "DevotionalAudioSession")
    session.setCallback(object : MediaSession.Callback() {
      override fun onPlay() {
        currentIsPlaying = true
        updateMediaSessionAndForeground()
        DevotionalAudioModule.emitAction("play")
      }

      override fun onPause() {
        currentIsPlaying = false
        updateMediaSessionAndForeground()
        DevotionalAudioModule.emitAction("pause")
      }

      override fun onStop() {
        DevotionalAudioModule.emitAction("stop")
        stopForegroundAndSelf()
      }
    })
    session.isActive = true
    mediaSession = session
  }

  private fun updateMediaSessionAndForeground() {
    val session = mediaSession ?: run {
      setupMediaSession()
      mediaSession!!
    }

    val metadataBuilder = MediaMetadata.Builder()
      .putString(MediaMetadata.METADATA_KEY_TITLE, currentTitle)
      .putString(MediaMetadata.METADATA_KEY_ARTIST, currentArtist)

    artworkBitmap?.let {
      metadataBuilder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, it)
    }
    session.setMetadata(metadataBuilder.build())

    val actions = PlaybackState.ACTION_PLAY_PAUSE or
      PlaybackState.ACTION_STOP or
      if (currentIsPlaying) PlaybackState.ACTION_PAUSE else PlaybackState.ACTION_PLAY

    val state = if (currentIsPlaying) {
      PlaybackState.STATE_PLAYING
    } else {
      PlaybackState.STATE_PAUSED
    }

    session.setPlaybackState(
      PlaybackState.Builder()
        .setActions(actions)
        .setState(state, PlaybackState.PLAYBACK_POSITION_UNKNOWN, if (currentIsPlaying) 1.0f else 0.0f)
        .build()
    )

    val notification = buildNotification(session)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(
        NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
      )
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }
  }

  private fun buildNotification(session: MediaSession): Notification {
    val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    val launchIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val contentIntent = launchIntent?.let {
      PendingIntent.getActivity(this, 100, it, pendingFlags)
    }

    val toggleIntent = Intent(this, DevotionalAudioService::class.java).apply {
      action = ACTION_TOGGLE_PLAY_PAUSE
    }
    val togglePendingIntent = PendingIntent.getService(this, 101, toggleIntent, pendingFlags)

    val stopIntent = Intent(this, DevotionalAudioService::class.java).apply {
      action = ACTION_STOP
    }
    val stopPendingIntent = PendingIntent.getService(this, 102, stopIntent, pendingFlags)

    val playPauseIcon = if (currentIsPlaying) {
      android.R.drawable.ic_media_pause
    } else {
      android.R.drawable.ic_media_play
    }
    val playPauseLabel = if (currentIsPlaying) "Pause" else "Play"

    val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      Notification.Builder(this, CHANNEL_ID)
    } else {
      @Suppress("DEPRECATION")
      Notification.Builder(this)
    }

    val smallIcon = if (applicationInfo.icon != 0) {
      applicationInfo.icon
    } else {
      android.R.drawable.ic_media_play
    }

    builder
      .setContentTitle(currentTitle)
      .setContentText(currentArtist)
      .setSmallIcon(smallIcon)
      .setVisibility(Notification.VISIBILITY_PUBLIC)
      .setOngoing(currentIsPlaying)
      .setOnlyAlertOnce(true)
      .setDeleteIntent(stopPendingIntent)
      .setStyle(
        Notification.MediaStyle()
          .setMediaSession(session.sessionToken)
          .setShowActionsInCompactView(0, 1)
      )
      .addAction(
        Notification.Action.Builder(
          Icon.createWithResource(this, playPauseIcon),
          playPauseLabel,
          togglePendingIntent
        ).build()
      )
      .addAction(
        Notification.Action.Builder(
          Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
          "Stop",
          stopPendingIntent
        ).build()
      )

    artworkBitmap?.let { builder.setLargeIcon(it) }
    contentIntent?.let { builder.setContentIntent(it) }

    return builder.build()
  }

  private fun stopForegroundAndSelf() {
    mediaSession?.isActive = false
    stopForeground(STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      val existing = manager.getNotificationChannel(CHANNEL_ID)
      if (existing == null) {
        val channel = NotificationChannel(
          CHANNEL_ID,
          "Audio Playback",
          NotificationManager.IMPORTANCE_LOW
        ).apply {
          description = "Controls for devotional audio playback"
          lockscreenVisibility = Notification.VISIBILITY_PUBLIC
          setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
      }
    }
  }

  private fun loadAppIconBitmap(): Bitmap? {
    return try {
      val drawable = packageManager.getApplicationIcon(packageName)
      if (drawable is BitmapDrawable && drawable.bitmap != null) {
        drawable.bitmap
      } else {
        val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: 128
        val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: 128
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        bitmap
      }
    } catch (_: Exception) {
      null
    }
  }
}
