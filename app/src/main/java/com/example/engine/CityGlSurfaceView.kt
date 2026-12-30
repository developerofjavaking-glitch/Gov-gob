package com.example.engine

import android.content.Context
import android.opengl.GLSurfaceView
import android.view.KeyEvent
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay

class CityGlSurfaceView(
    context: Context,
    cityScene: GlbCityScene,
    collision: WorldCollision,
    audioManager: SimpleAudioManager,
    private val input: GameInputState,
    onHudUpdate: (HudSnapshot) -> Unit
) : GLSurfaceView(context) {

    private val renderer: CityGlRenderer

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(FallbackEs3ConfigChooser())
        preserveEGLContextOnPause = true
        isFocusable = true
        isFocusableInTouchMode = true
        keepScreenOn = true

        renderer = CityGlRenderer(
            cityScene = cityScene,
            collision = collision,
            audioManager = audioManager,
            input = input,
            onHudUpdate = onHudUpdate
        )
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val isInitialPress = (event?.repeatCount ?: 0) == 0
        return when (keyCode) {
            KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_DPAD_UP -> { input.kbForward.set(true); true }
            KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_DPAD_DOWN -> { input.kbBack.set(true); true }
            KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_DPAD_LEFT -> { input.kbLeft.set(true); true }
            KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_DPAD_RIGHT -> { input.kbRight.set(true); true }
            KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> { input.kbSprint.set(true); true }
            KeyEvent.KEYCODE_SPACE -> {
                input.kbHandbrake.set(true)
                if (isInitialPress) input.queueJump()
                true
            }
            KeyEvent.KEYCODE_C -> { if (isInitialPress) input.queueCrouchToggle(); true }
            KeyEvent.KEYCODE_T -> { if (isInitialPress) input.queueCycleAtmosphere(); true }
            KeyEvent.KEYCODE_F, KeyEvent.KEYCODE_E -> { if (isInitialPress) input.queueEnterExit(); true }
            KeyEvent.KEYCODE_H -> { if (isInitialPress) input.queueHorn(); true }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_DPAD_UP -> { input.kbForward.set(false); true }
            KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_DPAD_DOWN -> { input.kbBack.set(false); true }
            KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_DPAD_LEFT -> { input.kbLeft.set(false); true }
            KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_DPAD_RIGHT -> { input.kbRight.set(false); true }
            KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> { input.kbSprint.set(false); true }
            KeyEvent.KEYCODE_SPACE -> { input.kbHandbrake.set(false); true }
            else -> super.onKeyUp(keyCode, event)
        }
    }

    override fun onPause() {
        clearKeyboardState()
        super.onPause()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        if (!hasWindowFocus) clearKeyboardState()
        super.onWindowFocusChanged(hasWindowFocus)
    }

    private fun clearKeyboardState() {
        input.kbForward.set(false)
        input.kbBack.set(false)
        input.kbLeft.set(false)
        input.kbRight.set(false)
        input.kbSprint.set(false)
        input.kbHandbrake.set(false)
    }

    /**
     * Picks the best available OpenGL ES 3.0 EGLConfig:
     * prefers RGBA8888 + Depth 24, falling back cleanly to RGBA8888 + Depth 16,
     * RGB565 + Depth 16, or any ES2/ES3-compatible config with depth >= 16.
     */
    private class FallbackEs3ConfigChooser : EGLConfigChooser {
        private val eglOpenGlEs2Bit = 0x0004
        private val candidates = listOf(
            intArrayOf(
                EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8, EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 24, EGL10.EGL_STENCIL_SIZE, 0,
                EGL10.EGL_RENDERABLE_TYPE, eglOpenGlEs2Bit, EGL10.EGL_NONE
            ),
            intArrayOf(
                EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8, EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 16, EGL10.EGL_STENCIL_SIZE, 0,
                EGL10.EGL_RENDERABLE_TYPE, eglOpenGlEs2Bit, EGL10.EGL_NONE
            ),
            intArrayOf(
                EGL10.EGL_RED_SIZE, 5, EGL10.EGL_GREEN_SIZE, 6, EGL10.EGL_BLUE_SIZE, 5,
                EGL10.EGL_DEPTH_SIZE, 16, EGL10.EGL_STENCIL_SIZE, 0,
                EGL10.EGL_RENDERABLE_TYPE, eglOpenGlEs2Bit, EGL10.EGL_NONE
            ),
            intArrayOf(
                EGL10.EGL_DEPTH_SIZE, 16,
                EGL10.EGL_RENDERABLE_TYPE, eglOpenGlEs2Bit, EGL10.EGL_NONE
            )
        )

        override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
            val numConfig = IntArray(1)
            val configs = arrayOfNulls<EGLConfig>(16)
            for (spec in candidates) {
                if (egl.eglChooseConfig(display, spec, configs, configs.size, numConfig) && numConfig[0] > 0) {
                    val chosen = configs[0]
                    if (chosen != null) return chosen
                }
            }
            // Final last-resort fallback to any reported config
            if (egl.eglChooseConfig(display, intArrayOf(EGL10.EGL_NONE), configs, configs.size, numConfig) && numConfig[0] > 0) {
                configs[0]?.let { return it }
            }
            throw IllegalArgumentException("No compatible EGLConfig found for OpenGL ES 3.0")
        }
    }
}
