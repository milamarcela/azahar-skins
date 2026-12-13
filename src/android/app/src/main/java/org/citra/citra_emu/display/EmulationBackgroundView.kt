// Copyright 2026 Azahar Emulator Project
// Licensed under GPLv3 or any later version
// Refer to the LICENSE.txt file included.

package org.citra.citra_emu.display

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.util.AttributeSet
import android.view.View
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.citra.citra_emu.display.skin.DeltaSkin
import org.citra.citra_emu.display.skin.SkinGeometry
import org.citra.citra_emu.display.skin.SkinStore
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** An in-app decoration layer which never draws in a native game-screen rectangle. */
class EmulationBackgroundView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {
    var secondaryDisplay: Boolean = false
    private var observation: CoroutineScope? = null
    private var bitmap: Bitmap? = null
    private var layout: EmulationBackgroundLayout? = null
    private var skin: DeltaSkin? = null
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        observation = scope
        val store = EmulationBackgroundStore.get(context)
        val skinStore = SkinStore.get(context)
        scope.launch { store.load() }
        scope.launch {
            combine(
                store.image,
                EmulationBackgroundLayouts.forDisplay(secondaryDisplay),
                skinStore.skin
            ) { image, regions, activeSkin ->
                Triple(image, regions, activeSkin)
            }.collect { (image, regions, activeSkin) ->
                bitmap = image
                layout = regions
                skin = activeSkin
                invalidate()
            }
        }
    }

    override fun onDetachedFromWindow() {
        observation?.cancel()
        observation = null
        bitmap = null
        layout = null
        skin = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val activeSkin = skin
        if (activeSkin != null && !secondaryDisplay) {
            drawSkin(canvas, activeSkin)
        } else {
            EmulationBackgroundPainter.draw(canvas, bitmap, layout, width, height, paint)
        }
    }

    private fun drawSkin(canvas: Canvas, activeSkin: DeltaSkin) {
        if (width <= 0 || height <= 0) return
        val skinLayout = (if (height > width) activeSkin.portrait else activeSkin.landscape) ?: return
        val geometry = SkinGeometry(skinLayout, width, height)
        val image = SkinStore.get(context)
            .render(skinLayout.background, geometry.canvasWidth, geometry.canvasHeight)
        if (image == null) {
            android.util.Log.e("SkinBackground", "No background image for ${skinLayout.background}")
            return
        }
        val saved = canvas.save()
        // Cut the game screens out using the skin's own rectangles, so the result never depends
        // on the timing of native layout callbacks.
        skinLayout.screens.forEach { canvas.clipOutRect(geometry.rect(it.output)) }
        canvas.drawColor(Color.BLACK)
        canvas.drawBitmap(image, geometry.offsetX, geometry.offsetY, paint)
        canvas.restoreToCount(saved)
    }
}

internal object EmulationBackgroundPainter {
    fun draw(
        canvas: Canvas,
        bitmap: Bitmap?,
        layout: EmulationBackgroundLayout?,
        width: Int,
        height: Int,
        paint: Paint
    ) {
        val image = bitmap ?: return
        val regions = layout ?: return
        // A resize may arrive before its native layout. Draw nothing until both agree.
        if (regions.width != width || regions.height != height) return
        val saved = canvas.save()
        for (screen in regions.screens) canvas.clipOutRect(screen)
        canvas.drawBitmap(image, null, Rect(0, 0, width, height), paint)
        canvas.restoreToCount(saved)
    }
}
