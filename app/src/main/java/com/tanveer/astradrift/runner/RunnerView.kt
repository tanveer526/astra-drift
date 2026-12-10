package com.tanveer.astradrift.runner

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import kotlin.math.abs

/**
 * GL surface with swipe/tap controls.
 *
 *  - tap / swipe up  : jump (tap again mid-air for a double jump)
 *  - swipe down      : slide / dive
 *  - swipe left/right: change lane
 */
class RunnerView(
    context: Context,
    private val engine: RunnerEngine,
    renderer: RunnerRenderer
) : GLSurfaceView(context) {

    private var downX = 0f
    private var downY = 0f
    private var tracking = false

    init {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 0, 16, 0)
        preserveEGLContextOnPause = true
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
        isFocusable = true
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                tracking = true
            }

            MotionEvent.ACTION_UP -> {
                if (tracking) {
                    tracking = false
                    handleGesture(event.x - downX, event.y - downY)
                }
                performClick()
            }

            MotionEvent.ACTION_CANCEL -> tracking = false
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun handleGesture(dx: Float, dy: Float) {
        when (engine.state) {
            RunState.READY -> {
                engine.request(Command.START)
                return
            }

            RunState.OVER, RunState.PAUSED -> return
            RunState.RUNNING -> Unit
        }

        val swipeX = dp(26f)
        val swipeY = dp(30f)

        when {
            abs(dx) > swipeX && abs(dx) > abs(dy) * 1.15f -> {
                engine.request(if (dx > 0f) Command.RIGHT else Command.LEFT)
            }

            dy < -swipeY -> engine.request(Command.JUMP)
            dy > swipeY -> engine.request(Command.SLIDE)
            else -> engine.request(Command.JUMP)
        }
    }
}
