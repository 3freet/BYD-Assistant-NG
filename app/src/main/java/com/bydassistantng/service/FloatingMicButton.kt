package com.bydassistantng.service

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.WindowManager
import android.widget.ImageView
import com.bydassistantng.R
import com.bydassistantng.util.AppLogger

/**
 * A round microphone button that floats over every app, in the top left corner, the way the voice command button sits in DriveDeck.
 *
 * It is an accessibility overlay, the same kind of window the status banner uses, so it needs no permission of its own. A tap does
 * what the steering-wheel button does, through [onTap].
 */
class FloatingMicButton(private val context: Context, private val onTap: () -> Unit) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var button: ImageView? = null

    fun show() {
        if (button != null) return
        val size = dp(64)
        val view = ImageView(context).apply {
            setImageResource(R.drawable.ic_banner_mic)
            setColorFilter(0xFF0B0F14.toInt())
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xFF4FC3F7.toInt())
            }
            elevation = dp(6).toFloat()
            contentDescription = context.getString(R.string.home_talk)
            setOnClickListener {
                AppLogger.log(TAG, "Floating mic tapped")
                onTap()
            }
        }
        val params = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // Touchable on purpose (unlike the banner), and never focusable, so the app underneath keeps the keyboard.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(66) // just under the head unit's status bar, like the banner
        }
        try {
            windowManager.addView(view, params)
            button = view
            AppLogger.log(TAG, "Floating mic shown, top left")
        } catch (e: Throwable) {
            AppLogger.logError(TAG, "Could not add the floating mic button", e)
        }
    }

    fun release() {
        val view = button ?: return
        runCatching { windowManager.removeView(view) }
        button = null
    }

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density + 0.5f).toInt()

    private companion object {
        const val TAG = "FloatingMic"
    }
}
