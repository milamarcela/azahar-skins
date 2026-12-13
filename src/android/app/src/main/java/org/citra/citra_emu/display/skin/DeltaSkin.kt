// Personal build: Delta/Manic skin support (not for upstream submission).
// Licensed under GPLv3 or any later version

package org.citra.citra_emu.display.skin

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal data class SkinRect(val x: Float, val y: Float, val width: Float, val height: Float)

internal data class SkinScreen(val output: SkinRect, val input: SkinRect)

internal enum class SkinItemKind { BUTTON, DPAD, THUMBSTICK, TOUCHSCREEN }

internal data class SkinItem(
    val kind: SkinItemKind,
    /** BUTTON: input names (a, b, l1...). THUMBSTICK: "left" or "right". */
    val inputs: List<String>,
    val frame: SkinRect,
    /** File name of the PDF/PNG drawn for this item, if any. */
    val asset: String?,
    /** THUMBSTICK only: knob size in skin units. */
    val assetWidth: Float,
    val assetHeight: Float
)

internal data class SkinLayout(
    val mappingWidth: Float,
    val mappingHeight: Float,
    val background: String?,
    val screens: List<SkinScreen>,
    val items: List<SkinItem>
) {
    /** The top screen is the one whose input frame starts highest in the source image. */
    val topScreen: SkinScreen? get() = screens.minByOrNull { it.input.y }
    val bottomScreen: SkinScreen?
        get() = if (screens.size >= 2) screens.maxByOrNull { it.input.y } else null
}

internal data class DeltaSkin(
    val name: String,
    val portrait: SkinLayout?,
    val landscape: SkinLayout?
)

/** Reads the info.json of a Delta skin (also used by Manic EMU skins). */
internal object DeltaSkinParser {
    private val DEVICES = listOf("iphone", "ipad")
    private val SCREEN_TYPES = listOf("edgeToEdge", "standard")

    @Throws(JSONException::class)
    fun parse(json: String): DeltaSkin {
        val root = JSONObject(json)
        val name = root.optString("name", "Skin")
        val representations = root.getJSONObject("representations")
        val portrait = findLayout(representations, "portrait")
        val landscape = findLayout(representations, "landscape")
        if (portrait == null && landscape == null) {
            throw JSONException("Skin has no usable portrait or landscape layout")
        }
        return DeltaSkin(name, portrait, landscape)
    }

    private fun findLayout(representations: JSONObject, orientation: String): SkinLayout? {
        for (device in DEVICES) {
            val deviceObject = representations.optJSONObject(device) ?: continue
            for (type in SCREEN_TYPES) {
                val typeObject = deviceObject.optJSONObject(type) ?: continue
                val layout = typeObject.optJSONObject(orientation) ?: continue
                parseLayout(layout)?.let { return it }
            }
        }
        return null
    }

    private fun parseLayout(o: JSONObject): SkinLayout? {
        val mapping = o.optJSONObject("mappingSize") ?: return null
        val mappingWidth = mapping.optDouble("width", 0.0).toFloat()
        val mappingHeight = mapping.optDouble("height", 0.0).toFloat()
        if (mappingWidth <= 0f || mappingHeight <= 0f) return null

        val background = o.optJSONObject("assets")?.let { assets ->
            assets.optString("resizable").ifEmpty { assets.optString("large") }
                .ifEmpty { assets.optString("medium") }
                .ifEmpty { assets.optString("small") }
        }?.takeIf { it.isNotEmpty() }

        val screens = ArrayList<SkinScreen>()
        o.optJSONArray("screens")?.let { array ->
            for (i in 0 until array.length()) {
                val screen = array.optJSONObject(i) ?: continue
                val output = screen.rect("outputFrame") ?: continue
                val input = screen.rect("inputFrame") ?: SkinRect(0f, 0f, 1f, 1f)
                screens.add(SkinScreen(output, input))
            }
        }

        val items = ArrayList<SkinItem>()
        o.optJSONArray("items")?.let { array ->
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                parseItem(item)?.let { items.add(it) }
            }
        }
        return SkinLayout(mappingWidth, mappingHeight, background, screens, items)
    }

    private fun parseItem(o: JSONObject): SkinItem? {
        val frame = o.rect("frame") ?: return null
        val inputs = o.opt("inputs")
        val asset = o.optJSONObject("asset")?.optString("normal")?.takeIf { it.isNotEmpty() }

        val thumbstick = o.optJSONObject("thumbstick")
        if (thumbstick != null) {
            val up = (inputs as? JSONObject)?.optString("up").orEmpty()
            val side = if (up.startsWith("right", ignoreCase = true)) "right" else "left"
            val name = thumbstick.optString("name").takeIf { it.isNotEmpty() } ?: return null
            return SkinItem(
                SkinItemKind.THUMBSTICK,
                listOf(side),
                frame,
                name,
                thumbstick.optDouble("width", frame.width.toDouble()).toFloat(),
                thumbstick.optDouble("height", frame.height.toDouble()).toFloat()
            )
        }
        return when (inputs) {
            is JSONObject -> {
                if (inputs.optString("x").startsWith("touchScreen", ignoreCase = true)) {
                    SkinItem(SkinItemKind.TOUCHSCREEN, emptyList(), frame, null, 0f, 0f)
                } else {
                    SkinItem(SkinItemKind.DPAD, emptyList(), frame, asset, 0f, 0f)
                }
            }

            is JSONArray -> {
                val names = (0 until inputs.length()).map { inputs.optString(it) }
                SkinItem(SkinItemKind.BUTTON, names, frame, asset, 0f, 0f)
            }

            else -> null
        }
    }

    private fun JSONObject.rect(key: String): SkinRect? {
        val r = optJSONObject(key) ?: return null
        return SkinRect(
            r.optDouble("x", 0.0).toFloat(),
            r.optDouble("y", 0.0).toFloat(),
            r.optDouble("width", 0.0).toFloat(),
            r.optDouble("height", 0.0).toFloat()
        )
    }
}
