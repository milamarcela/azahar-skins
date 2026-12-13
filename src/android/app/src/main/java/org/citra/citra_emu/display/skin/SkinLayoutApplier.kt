// Personal build: Delta/Manic skin support (not for upstream submission).
// Licensed under GPLv3 or any later version

package org.citra.citra_emu.display.skin

import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import kotlin.math.min
import kotlin.math.roundToInt
import org.citra.citra_emu.CitraApplication
import org.citra.citra_emu.NativeLibrary
import org.citra.citra_emu.display.PortraitScreenLayout
import org.citra.citra_emu.display.ScreenLayout
import org.citra.citra_emu.features.settings.model.CitraSettings
import org.citra.citra_emu.features.settings.model.IntSetting
import org.citra.citra_emu.features.settings.utils.SettingsFile

/** Maps a skin's coordinate space onto the emulation surface (uniform scale, centered). */
internal class SkinGeometry(
    val layout: SkinLayout,
    val surfaceWidth: Int,
    val surfaceHeight: Int
) {
    val scale: Float = min(
        surfaceWidth / layout.mappingWidth,
        surfaceHeight / layout.mappingHeight
    )
    val offsetX: Float = (surfaceWidth - layout.mappingWidth * scale) / 2f
    val offsetY: Float = (surfaceHeight - layout.mappingHeight * scale) / 2f
    val canvasWidth: Int get() = (layout.mappingWidth * scale).roundToInt()
    val canvasHeight: Int get() = (layout.mappingHeight * scale).roundToInt()

    fun length(value: Float): Int = (value * scale).roundToInt()

    fun rect(r: SkinRect): Rect = Rect(
        (offsetX + r.x * scale).roundToInt(),
        (offsetY + r.y * scale).roundToInt(),
        (offsetX + (r.x + r.width) * scale).roundToInt(),
        (offsetY + (r.y + r.height) * scale).roundToInt()
    )
}

/**
 * While a skin is installed, writes the skin's screen positions into the custom layout settings so
 * the native renderer draws the two 3DS screens exactly where the skin has them.
 */
internal object SkinLayoutApplier {
    private val handler = Handler(Looper.getMainLooper())
    private var ownsPortrait = false
    private var ownsLandscape = false
    private var previousPortraitLayout = PortraitScreenLayout.TOP_FULL_WIDTH.int
    private var previousLandscapeLayout = ScreenLayout.LARGE_SCREEN.int

    /** Called from the native layout callback (any thread). */
    fun onNativeLayout(secondary: Boolean, width: Int, height: Int) {
        if (secondary || width <= 0 || height <= 0) return
        handler.post { apply(width, height) }
    }

    private fun apply(width: Int, height: Int) {
        val store = SkinStore.get(CitraApplication.appContext)
        val portrait = NativeLibrary.isPortraitMode()
        val skin = store.skin.value
        if (skin == null) {
            restore(portrait)
            return
        }
        val layout = (if (portrait) skin.portrait else skin.landscape) ?: return
        val top = layout.topScreen ?: return
        val bottom = layout.bottomScreen ?: return
        val geometry = SkinGeometry(layout, width, height)
        val topRect = geometry.rect(top.output)
        val bottomRect = geometry.rect(bottom.output)

        var changed = false
        if (portrait) {
            if (!ownsPortrait) {
                previousPortraitLayout =
                    CitraSettings.activeSettings.get(IntSetting.PORTRAIT_SCREEN_LAYOUT)
                ownsPortrait = true
            }
            changed = put(
                IntSetting.PORTRAIT_SCREEN_LAYOUT,
                PortraitScreenLayout.CUSTOM_PORTRAIT_LAYOUT.int
            ) or changed
            changed = put(IntSetting.PORTRAIT_TOP_X, topRect.left) or changed
            changed = put(IntSetting.PORTRAIT_TOP_Y, topRect.top) or changed
            changed = put(IntSetting.PORTRAIT_TOP_WIDTH, topRect.width()) or changed
            changed = put(IntSetting.PORTRAIT_TOP_HEIGHT, topRect.height()) or changed
            changed = put(IntSetting.PORTRAIT_BOTTOM_X, bottomRect.left) or changed
            changed = put(IntSetting.PORTRAIT_BOTTOM_Y, bottomRect.top) or changed
            changed = put(IntSetting.PORTRAIT_BOTTOM_WIDTH, bottomRect.width()) or changed
            changed = put(IntSetting.PORTRAIT_BOTTOM_HEIGHT, bottomRect.height()) or changed
        } else {
            if (!ownsLandscape) {
                previousLandscapeLayout =
                    CitraSettings.activeSettings.get(IntSetting.SCREEN_LAYOUT)
                ownsLandscape = true
            }
            changed = put(IntSetting.SCREEN_LAYOUT, ScreenLayout.CUSTOM_LAYOUT.int) or changed
            changed = put(IntSetting.LANDSCAPE_TOP_X, topRect.left) or changed
            changed = put(IntSetting.LANDSCAPE_TOP_Y, topRect.top) or changed
            changed = put(IntSetting.LANDSCAPE_TOP_WIDTH, topRect.width()) or changed
            changed = put(IntSetting.LANDSCAPE_TOP_HEIGHT, topRect.height()) or changed
            changed = put(IntSetting.LANDSCAPE_BOTTOM_X, bottomRect.left) or changed
            changed = put(IntSetting.LANDSCAPE_BOTTOM_Y, bottomRect.top) or changed
            changed = put(IntSetting.LANDSCAPE_BOTTOM_WIDTH, bottomRect.width()) or changed
            changed = put(IntSetting.LANDSCAPE_BOTTOM_HEIGHT, bottomRect.height()) or changed
        }
        if (changed) {
            NativeLibrary.reloadSettings()
            NativeLibrary.updateFramebuffer(portrait)
        }
    }

    /** After the skin is removed, give the layout setting back to what it was before. */
    private fun restore(portrait: Boolean) {
        var changed = false
        if (portrait && ownsPortrait) {
            changed = put(IntSetting.PORTRAIT_SCREEN_LAYOUT, previousPortraitLayout)
            ownsPortrait = false
        } else if (!portrait && ownsLandscape) {
            changed = put(IntSetting.SCREEN_LAYOUT, previousLandscapeLayout)
            ownsLandscape = false
        }
        if (changed) {
            NativeLibrary.reloadSettings()
            NativeLibrary.updateFramebuffer(portrait)
        }
    }

    private fun put(setting: IntSetting, value: Int): Boolean {
        val clamped = value.coerceIn(0, 65535)
        val settings = CitraSettings.activeSettings
        if (settings.get(setting) == clamped) return false
        settings.setByCurrentState(setting, clamped)
        SettingsFile.saveSetting(setting, settings)
        return true
    }
}
