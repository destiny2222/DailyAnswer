package com.thedailyanswer

import android.content.Intent
import androidx.core.content.ContextCompat
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod
import com.facebook.react.modules.core.DeviceEventManagerModule
import java.lang.ref.WeakReference

class DevotionalAudioModule(
  private val reactContext: ReactApplicationContext
) : ReactContextBaseJavaModule(reactContext) {

  companion object {
    const val NAME = "DevotionalAudioNotification"
    const val EVENT_NAME = "DevotionalAudioAction"

    @Volatile
    private var contextRef: WeakReference<ReactApplicationContext>? = null

    fun emitAction(action: String) {
      val ctx = contextRef?.get() ?: return
      if (!ctx.hasActiveReactInstance()) return
      try {
        ctx
          .getJSModule(DeviceEventManagerModule.RCTDeviceEventEmitter::class.java)
          .emit(EVENT_NAME, action)
      } catch (_: Exception) {
        // Ignore if JS bridge is tearing down
      }
    }
  }

  init {
    contextRef = WeakReference(reactContext)
  }

  override fun getName(): String = NAME

  @ReactMethod
  fun show(title: String, artist: String, isPlaying: Boolean) {
    contextRef = WeakReference(reactContext)
    val intent = Intent(reactContext, DevotionalAudioService::class.java).apply {
      action = DevotionalAudioService.ACTION_SHOW
      putExtra(DevotionalAudioService.EXTRA_TITLE, title)
      putExtra(DevotionalAudioService.EXTRA_ARTIST, artist)
      putExtra(DevotionalAudioService.EXTRA_IS_PLAYING, isPlaying)
    }
    try {
      if (DevotionalAudioService.isRunning) {
        reactContext.startService(intent)
      } else {
        ContextCompat.startForegroundService(reactContext, intent)
      }
    } catch (_: Exception) {
      // Avoid crashing if OS blocks foreground service start while backgrounded
    }
  }

  @ReactMethod
  fun stop() {
    val intent = Intent(reactContext, DevotionalAudioService::class.java)
    try {
      reactContext.stopService(intent)
    } catch (_: Exception) {
      // Ignore if service is not running
    }
  }

  @ReactMethod
  fun addListener(eventName: String) {
    // Required for NativeEventEmitter
  }

  @ReactMethod
  fun removeListeners(count: Int) {
    // Required for NativeEventEmitter
  }
}
