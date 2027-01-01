package com.chronicproductions.launcher

import android.content.Context
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

/**
 * App grid / dock adapter: icon + label, tap to launch.
 * The current look (see ThemeRotation) styles the icons: every look
 * maps the icon onto a black-to-accent duotone ramp (so the icon's
 * shading survives and apps stay recognizable), and round/square
 * looks clip the icon to a matching tile shape.
 */
class AppAdapter(
    private val context: Context,
    private val apps: List<ResolveInfo>,
    private val look: ThemeRotation.LookTheme = ThemeRotation.lookFor(null),
    private val onAppClicked: (ResolveInfo) -> Unit,
    private val onAppLongClicked: ((ResolveInfo) -> Unit)? = null,
    // Dock items get their own fixed-width layout: item_app is
    // match_parent, which in the horizontal dock made every item a
    // full dock-width wide and pushed all but the first off-screen.
    private val dock: Boolean = false,
    private val fontName: String? = null,
    private val iconName: String? = null,
    // Dock slot width in px (screen width / 4), so all 4 dock apps
    // fit even at narrow widths / display zoom instead of the 4th
    // sliding off-screen. Null keeps the layout's fixed width.
    private val itemWidthPx: Int? = null
) : RecyclerView.Adapter<AppAdapter.AppViewHolder>() {

    // Labels cached per adapter: loadLabel hits PackageManager on
    // every bind otherwise, which janks scrolling.
    private val labelCache = mutableMapOf<String, CharSequence>()

    class AppViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.appIcon)
        val label: TextView = view.findViewById(R.id.appLabel)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(if (dock) R.layout.item_dock else R.layout.item_app, parent, false)
        if (dock && itemWidthPx != null) {
            view.layoutParams = RecyclerView.LayoutParams(
                itemWidthPx, ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        return AppViewHolder(view)
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        val app = apps[position]
        val pm = context.packageManager
        holder.icon.setImageDrawable(app.loadIcon(pm))
        styleIcon(holder.icon, look, iconName)
        holder.label.text = labelCache.getOrPut(app.activityInfo.packageName) {
            app.loadLabel(pm)
        }
        holder.label.typeface = typefaceFor(fontName)
        holder.label.setTextColor(labelColor(look))
        holder.itemView.setOnClickListener { onAppClicked(app) }
        holder.itemView.setOnLongClickListener {
            onAppLongClicked?.invoke(app)
            // Always consume: returning false lets Android deliver
            // the click on release, so long-pressing a dock app
            // (no handler) used to launch it.
            true
        }
    }

    override fun getItemCount(): Int = apps.size

    companion object {
        private val typefaceCache = mutableMapOf<String?, Typeface>()

        /** Label typeface for the applied font hint/suggestion. */
        fun typefaceFor(fontName: String?): Typeface =
            typefaceCache.getOrPut(fontName) {
                when (fontName) {
                    "Condensed" -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
                    "Bold Sans" -> Typeface.DEFAULT_BOLD
                    "Mono Clock" -> Typeface.MONOSPACE
                    "Rounded Sans" -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    else -> Typeface.DEFAULT
                }
            }

        /**
         * Style one icon for the current look. Shared with
         * HomeAdapter for loose apps on the home grid.
         *
         * Detailed tile, recognizable glyph: the app icon itself
         * is mapped onto a black-to-accent duotone ramp (never a
         * plain SRC_ATOP color filter, which turned adaptive
         * icons into identical solid blocks), then framed by a
         * gradient tile with a glow stroke, a top shine and an
         * inner bottom shadow. Each look recolors tile, stroke,
         * shine and label together.
         */
        fun styleIcon(
            icon: ImageView,
            look: ThemeRotation.LookTheme,
            iconName: String?
        ) {
            val density = icon.resources.displayMetrics.density
            val accent = Color.parseColor(look.accentHex)
            val accent2 = Color.parseColor(look.accent2Hex)
            icon.colorFilter = ColorMatrixColorFilter(duotoneMatrix(accent))
            // Shape from the look; an applied icon hint/suggestion
            // reshapes the tile, the look still owns the colors.
            var cornerDp = when (look.iconStyle) {
                ThemeRotation.IconStyle.ROUND -> 14f
                ThemeRotation.IconStyle.SQUARE -> 4f
                ThemeRotation.IconStyle.FILLED -> 10f
                ThemeRotation.IconStyle.OUTLINE -> 14f
            }
            var outlineOnly = look.iconStyle == ThemeRotation.IconStyle.OUTLINE
            when (iconName) {
                "Round Icons" -> { cornerDp = 14f; outlineOnly = false }
                "Square Icons" -> { cornerDp = 4f; outlineOnly = false }
                "Outline Icons" -> outlineOnly = true
            }
            val radius = cornerDp * density
            icon.background = tileBackground(look, accent, accent2, radius, density, outlineOnly)
            icon.foreground = shineOverlay(radius)
            // Clip glyph + shine to the tile shape; a background
            // alone sits behind the opaque icon and never shows.
            icon.clipToOutline = true
        }

        /** Label color for a look: accent lifted toward white. */
        fun labelColor(look: ThemeRotation.LookTheme): Int {
            val accent = Color.parseColor(look.accentHex)
            return Color.rgb(
                (Color.red(accent) + (255 - Color.red(accent)) * 0.35f).toInt(),
                (Color.green(accent) + (255 - Color.green(accent)) * 0.35f).toInt(),
                (Color.blue(accent) + (255 - Color.blue(accent)) * 0.35f).toInt()
            )
        }

        private fun tileBackground(
            look: ThemeRotation.LookTheme,
            accent: Int,
            accent2: Int,
            radiusPx: Float,
            density: Float,
            outlineOnly: Boolean
        ): GradientDrawable {
            val darkAccent = Color.rgb(
                (Color.red(accent) * 0.22f).toInt(),
                (Color.green(accent) * 0.22f).toInt(),
                (Color.blue(accent) * 0.22f).toInt()
            )
            val top = when {
                look.id == "gold" -> Color.parseColor("#1A1200")
                outlineOnly -> Color.argb(60, 0, 0, 0)
                else -> darkAccent
            }
            val bottom = if (outlineOnly) Color.TRANSPARENT else Color.BLACK
            return GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(top, bottom)
            ).apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusPx
                // Glow edge: secondary accent outside, brighter
                // than the duotone glyph so tiles read as lit.
                setStroke(
                    (1.2f * density).toInt().coerceAtLeast(1),
                    Color.argb(
                        if (outlineOnly) 230 else 200,
                        Color.red(accent2), Color.green(accent2), Color.blue(accent2)
                    )
                )
            }
        }

        /** Top shine + inner bottom shadow, drawn over the glyph. */
        private fun shineOverlay(radiusPx: Float): LayerDrawable {
            val shine = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.argb(64, 255, 255, 255),
                    Color.TRANSPARENT,
                    Color.TRANSPARENT
                )
            ).apply { cornerRadius = radiusPx }
            val shadow = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.TRANSPARENT,
                    Color.TRANSPARENT,
                    Color.argb(110, 0, 0, 0)
                )
            ).apply { cornerRadius = radiusPx }
            return LayerDrawable(arrayOf(shine, shadow))
        }

        /** Black-to-[accent] ramp keyed on icon luminance. */
        private fun duotoneMatrix(accent: Int): ColorMatrix {
            val lum = floatArrayOf(0.299f, 0.587f, 0.114f)
            val r = Color.red(accent) / 255f
            val g = Color.green(accent) / 255f
            val b = Color.blue(accent) / 255f
            return ColorMatrix(
                floatArrayOf(
                    lum[0] * r, lum[1] * r, lum[2] * r, 0f, 0f,
                    lum[0] * g, lum[1] * g, lum[2] * g, 0f, 0f,
                    lum[0] * b, lum[1] * b, lum[2] * b, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        }

    }
}
