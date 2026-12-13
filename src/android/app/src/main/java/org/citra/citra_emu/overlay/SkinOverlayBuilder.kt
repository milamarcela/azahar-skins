// Personal build: Delta/Manic skin support (not for upstream submission).
// Licensed under GPLv3 or any later version

package org.citra.citra_emu.overlay

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import org.citra.citra_emu.NativeLibrary
import org.citra.citra_emu.display.skin.DeltaSkin
import org.citra.citra_emu.display.skin.SkinGeometry
import org.citra.citra_emu.display.skin.SkinItem
import org.citra.citra_emu.display.skin.SkinItemKind
import org.citra.citra_emu.display.skin.SkinLayout
import org.citra.citra_emu.display.skin.SkinStore
import org.citra.citra_emu.features.input.Hotkey

/** The overlay controls built from a skin. */
internal class SkinControls(
    val buttons: List<InputOverlayDrawableButton>,
    val dpads: List<InputOverlayDrawableDpad>,
    val joysticks: List<InputOverlayDrawableJoystick>
)

/** Turns the items of a skin layout into the overlay drawables the emulator already uses. */
internal object SkinOverlayBuilder {
    private val BUTTON_IDS = mapOf(
        "a" to NativeLibrary.ButtonType.BUTTON_A,
        "b" to NativeLibrary.ButtonType.BUTTON_B,
        "x" to NativeLibrary.ButtonType.BUTTON_X,
        "y" to NativeLibrary.ButtonType.BUTTON_Y,
        "start" to NativeLibrary.ButtonType.BUTTON_START,
        "select" to NativeLibrary.ButtonType.BUTTON_SELECT,
        "l1" to NativeLibrary.ButtonType.TRIGGER_L,
        "r1" to NativeLibrary.ButtonType.TRIGGER_R,
        "l2" to NativeLibrary.ButtonType.BUTTON_ZL,
        "r2" to NativeLibrary.ButtonType.BUTTON_ZR,
        "quicksave" to Hotkey.QUICKSAVE.button,
        "quit" to Hotkey.CLOSE_GAME.button
    )

    fun build(
        res: Resources,
        skin: DeltaSkin,
        portrait: Boolean,
        width: Int,
        height: Int
    ): SkinControls? {
        val store = SkinStore.peek() ?: return null
        val layout: SkinLayout = (if (portrait) skin.portrait else skin.landscape) ?: return null
        if (width <= 0 || height <= 0) return null
        val geometry = SkinGeometry(layout, width, height)

        val buttons = ArrayList<InputOverlayDrawableButton>()
        val dpads = ArrayList<InputOverlayDrawableDpad>()
        val joysticks = ArrayList<InputOverlayDrawableJoystick>()
        var stickLeftUsed = false
        var stickRightUsed = false

        for (item in layout.items) {
            val rect = geometry.rect(item.frame)
            if (rect.width() <= 0 || rect.height() <= 0) continue
            when (item.kind) {
                SkinItemKind.BUTTON -> {
                    val id = item.inputs.firstNotNullOfOrNull { BUTTON_IDS[it.lowercase()] }
                        ?: continue
                    val normal = store.render(item.asset, rect.width(), rect.height()) ?: continue
                    val button = InputOverlayDrawableButton(
                        res, normal, darken(normal), id, 255
                    )
                    button.setBounds(rect.left, rect.top, rect.right, rect.bottom)
                    button.setPosition(rect.left, rect.top)
                    buttons.add(button)
                }

                SkinItemKind.DPAD -> {
                    val normal = store.render(item.asset, rect.width(), rect.height()) ?: continue
                    val pressed = darken(normal)
                    val dpad = InputOverlayDrawableDpad(
                        res, normal, pressed, pressed,
                        NativeLibrary.ButtonType.DPAD_UP,
                        NativeLibrary.ButtonType.DPAD_DOWN,
                        NativeLibrary.ButtonType.DPAD_LEFT,
                        NativeLibrary.ButtonType.DPAD_RIGHT,
                        255
                    )
                    dpad.setBounds(rect.left, rect.top, rect.right, rect.bottom)
                    dpad.setPosition(rect.left, rect.top)
                    dpads.add(dpad)
                }

                SkinItemKind.THUMBSTICK -> {
                    val right = item.inputs.firstOrNull() == "right"
                    if (right && stickRightUsed || !right && stickLeftUsed) continue
                    val joystick = buildJoystick(res, store, geometry, item, rect, right)
                        ?: continue
                    if (right) stickRightUsed = true else stickLeftUsed = true
                    joysticks.add(joystick)
                }

                SkinItemKind.TOUCHSCREEN -> Unit
            }
        }
        return SkinControls(buttons, dpads, joysticks)
    }

    private fun buildJoystick(
        res: Resources,
        store: SkinStore,
        geometry: SkinGeometry,
        item: SkinItem,
        rect: Rect,
        right: Boolean
    ): InputOverlayDrawableJoystick? {
        val knobWidth = geometry.length(item.assetWidth).coerceAtLeast(1)
        val knobHeight = geometry.length(item.assetHeight).coerceAtLeast(1)
        val knob = store.render(item.asset, knobWidth, knobHeight) ?: return null
        // The outer part has no art in a skin: it is an invisible touch area.
        val outer = Bitmap.createBitmap(rect.width(), rect.height(), Bitmap.Config.ARGB_8888)
        outer.eraseColor(Color.TRANSPARENT)
        val id = if (right) NativeLibrary.ButtonType.STICK_C else NativeLibrary.ButtonType.STICK_LEFT
        val joystick = InputOverlayDrawableJoystick(
            res,
            outer,
            knob,
            darken(knob),
            Rect(rect),
            Rect(0, 0, knobWidth, knobHeight),
            id,
            255
        )
        joystick.setPosition(rect.left, rect.top)
        return joystick
    }

    /** A copy of the bitmap with its colors dimmed, used as the "pressed" art. */
    private fun darken(source: Bitmap): Bitmap {
        val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        paint.colorFilter = ColorMatrixColorFilter(
            ColorMatrix(
                floatArrayOf(
                    0.6f, 0f, 0f, 0f, 0f,
                    0f, 0.6f, 0f, 0f, 0f,
                    0f, 0f, 0.6f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
        Canvas(result).drawBitmap(source, 0f, 0f, paint)
        return result
    }
}
