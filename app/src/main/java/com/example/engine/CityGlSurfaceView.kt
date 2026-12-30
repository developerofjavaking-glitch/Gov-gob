package com.example.engine

import android.content.Context
import android.opengl.GLSurfaceView
import android.view.KeyEvent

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
        setEGLContextClientVersion(2) // Runs universally on GLES 2.0, 3.0, 3.1, 3.2 & emulators
        setEGLConfigChooser(8, 8, 8, 8, 24, 0)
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
        return when (keyCode) {
            KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_DPAD_UP -> { input.kbForward.set(true); true }
            KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_DPAD_DOWN -> { input.kbBack.set(true); true }
            KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_DPAD_LEFT -> { input.kbLeft.set(true); true }
            KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_DPAD_RIGHT -> { input.kbRight.set(true); true }
            KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> { input.kbSprint.set(true); true }
            KeyEvent.KEYCODE_SPACE -> { input.queueJump(); true }
            KeyEvent.KEYCODE_C -> { input.queueCrouchToggle(); true }
            KeyEvent.KEYCODE_T -> { input.queueCycleAtmosphere(); true }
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
            else -> super.onKeyUp(keyCode, event)
        }
    }
}
