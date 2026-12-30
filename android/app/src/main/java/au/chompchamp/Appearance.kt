package au.chompchamp

import android.content.Context
import android.content.SharedPreferences
import android.graphics.drawable.GradientDrawable
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import kotlin.math.roundToInt

/**
 * Size and transparency of everything drawn over the map, plus the shared UI palette.
 * Map layer opacity lives in [MapLayers].
 */
class Appearance(private val ctx: Context, private val prefs: SharedPreferences) {

    private class Knob(val key: String, val title: String, val from: Float, val to: Float, val default: Float)

    private val knobs = listOf(
        Knob("field_scale", "Data field size", 0.6f, 2.0f, 1.0f),
        Knob("field_alpha", "Data field background", 0f, 1f, 0.7f),
        Knob("control_scale", "Button & panel size", 0.7f, 1.6f, 1.0f),
        Knob("control_alpha", "Button & panel opacity", 0.25f, 1f, 0.85f),
        Knob("ais_scale", "AIS vessel size", 0.5f, 2.0f, 1.0f),
        Knob("catch_scale", "Catch symbol size", 0.5f, 2.0f, 1.0f),
        Knob("place_scale", "Place name size", 0.6f, 2.0f, 1.0f),
        Knob("boat_scale", "Boat size", 0.5f, 2.5f, 1.0f),
        Knob("boat_alpha", "Boat opacity", 0.3f, 1f, 1.0f),
        Knob("measure_scale", "Measure size", 0.6f, 2.0f, 1.0f),
        Knob("measure_alpha", "Measure opacity", 0.3f, 1f, 1.0f),
    )

    private fun get(key: String) = prefs.getFloat("ui_$key", knobs.first { it.key == key }.default)

    val fieldScale get() = get("field_scale")
    val fieldAlpha get() = get("field_alpha")
    val controlScale get() = get("control_scale")
    val controlAlpha get() = get("control_alpha")
    val aisScale get() = get("ais_scale")
    val catchScale get() = get("catch_scale")
    val placeScale get() = get("place_scale")
    val boatScale get() = get("boat_scale")
    val boatAlpha get() = get("boat_alpha")
    val measureScale get() = get("measure_scale")
    val measureAlpha get() = get("measure_alpha")

    /** Your boat's shape and hull colour (BoatIcons). */
    var boatShape: BoatShape
        get() = BoatShape.entries.firstOrNull { it.key == prefs.getString("ui_boat_shape", null) } ?: BoatShape.ARROW
        set(v) = prefs.edit().putString("ui_boat_shape", v.key).apply()
    var boatColourKey: String
        get() = prefs.getString("ui_boat_colour", null) ?: "natural"
        set(v) = prefs.edit().putString("ui_boat_colour", v).apply()

    /** Velocity vector time for your boat and AIS vessels, minutes (Vectors). */
    var vectorMin: Int
        get() = prefs.getInt("ui_vector_min", Vectors.DEFAULT_MIN).takeIf { it in Vectors.TIMES } ?: Vectors.DEFAULT_MIN
        set(v) = prefs.edit().putInt("ui_vector_min", v).apply()

    /** Scale bar at the bottom right of the map. */
    var showScaleBar: Boolean
        get() = prefs.getBoolean("ui_scale_bar", true)
        set(v) = prefs.edit().putBoolean("ui_scale_bar", v).apply()

    /** Bag limits button, in Fish mode. */
    var showBagButton: Boolean
        get() = prefs.getBoolean("ui_bag_button", true)
        set(v) = prefs.edit().putBoolean("ui_bag_button", v).apply()

    /** Measure button, in Chart mode. */
    var showMeasureButton: Boolean
        get() = prefs.getBoolean("ui_measure_button", true)
        set(v) = prefs.edit().putBoolean("ui_measure_button", v).apply()

    /** The Measure tool's range ring (VRM). */
    var measureRing: Boolean
        get() = prefs.getBoolean("ui_measure_ring", true)
        set(v) = prefs.edit().putBoolean("ui_measure_ring", v).apply()

    /** Record / REC button, in every mode. Off: record from Trips & catches or the mode menu. */
    var showRecordButton: Boolean
        get() = prefs.getBoolean("ui_rec_button", true)
        set(v) = prefs.edit().putBoolean("ui_rec_button", v).apply()

    /** AIS vessel colours: stored key to label and colour. The first is the default. */
    val aisColours = listOf(
        Triple("light_green", "Light green", R.color.ais_light_green),
        Triple("teal", "Teal", R.color.ais_teal),
        Triple("light_blue", "Light blue", R.color.ais_light_blue),
    )
    var aisColourKey: String
        get() = prefs.getString("ais_colour", null)?.takeIf { k -> aisColours.any { it.first == k } } ?: aisColours[0].first
        set(v) = prefs.edit().putString("ais_colour", v).apply()
    val aisColour get() = ContextCompat.getColor(ctx, aisColours.first { it.first == aisColourKey }.third)

    /** Saved trip line colours: stored key to label and colour. The first is the default. */
    val tripColours = listOf(
        Triple("purple", "Dark purple", R.color.trip_purple),
        Triple("blue", "Blue", R.color.trip_blue),
        Triple("teal", "Teal", R.color.trip_teal),
        Triple("green", "Green", R.color.trip_green),
        Triple("red", "Red", R.color.trip_red),
        Triple("black", "Black", R.color.trip_black),
        Triple("white", "White", R.color.trip_white),
    )
    var tripColourKey: String
        get() = prefs.getString("ui_trip_colour", null)?.takeIf { k -> tripColours.any { it.first == k } } ?: tripColours[0].first
        set(v) = prefs.edit().putString("ui_trip_colour", v).apply()
    val tripColour get() = ContextCompat.getColor(ctx, tripColours.first { it.first == tripColourKey }.third)

    // ---- Palette ---------------------------------------------------------------

    val surface = ContextCompat.getColor(ctx, R.color.ui_surface)
    val onSurface = ContextCompat.getColor(ctx, R.color.ui_on_surface)
    val muted = ContextCompat.getColor(ctx, R.color.ui_muted)
    val accent = ContextCompat.getColor(ctx, R.color.ui_accent)
    val danger = ContextCompat.getColor(ctx, R.color.alert_danger)
    /** Red that reads well as small text on the dark panels. */
    val dangerText = ContextCompat.getColor(ctx, R.color.ui_danger_text)
    val warn = ContextCompat.getColor(ctx, R.color.alert_warn)
    val info = ContextCompat.getColor(ctx, R.color.alert_info)

    private val dp = ctx.resources.displayMetrics.density

    /** Rounded surface background at the given opacity (0..1), optionally with a dashed outline. */
    fun surfaceBg(alpha: Float, radiusDp: Float = 12f, color: Int = surface, dashedOutline: Boolean = false) =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * dp
            setColor(ColorUtils.setAlphaComponent(color, (alpha.coerceIn(0f, 1f) * 255).roundToInt()))
            if (dashedOutline) setStroke((2 * dp).roundToInt(), accent, 6 * dp, 4 * dp)
        }

    /** Tinted pill behind a value the user can change. */
    fun pillBg() = GradientDrawable().apply {
        cornerRadius = 14 * dp
        setColor(ColorUtils.setAlphaComponent(accent, 0x24))
        setStroke(dp.roundToInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(accent, 0x66))
    }

    fun circleBg(alpha: Float, color: Int = surface) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(ColorUtils.setAlphaComponent(color, (alpha.coerceIn(0f, 1f) * 255).roundToInt()))
    }

    // ---- Settings panel ----------------------------------------------------------------

    /** Fill the docked settings panel; [onChanged] re-applies the look live. */
    fun fillPanel(rows: SettingsPanel.Rows, onChanged: () -> Unit) {
        val groups = listOf(
            "Data field style · all modes" to listOf(knobs[0] to "Size", knobs[1] to "Background"),
            "Buttons and panels · all modes" to listOf(knobs[2] to "Size", knobs[3] to "Opacity"),
            "Map symbols" to listOf(knobs[4] to "AIS vessel size", knobs[5] to "Catch size", knobs[6] to "Place name size",
                knobs[7] to "Boat size", knobs[8] to "Boat opacity", knobs[9] to "Measure size", knobs[10] to "Measure opacity"),
        )
        for ((title, items) in groups) {
            rows.section(title)
            for ((k, label) in items) {
                rows.sliderRow(
                    label = label,
                    percent = pct(get(k.key)).roundToInt(),
                    percentFrom = pct(k.from).roundToInt(),
                    percentTo = pct(k.to).roundToInt(),
                    onPercent = { p ->
                        prefs.edit().putFloat("ui_${k.key}", p / 100f).apply()
                        onChanged()
                    },
                )
            }
        }
    }

    /** Back to the default sizes and transparency. */
    fun reset() {
        val e = prefs.edit()
        knobs.forEach { e.remove("ui_${it.key}") }
        e.apply()
    }

    private fun pct(v: Float) = (v * 100).roundToInt().toFloat()
}
