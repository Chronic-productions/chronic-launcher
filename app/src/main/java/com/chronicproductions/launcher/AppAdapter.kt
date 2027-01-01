package com.chronicproductions.launcher

import android.content.Context
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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
        holder.label.setTextColor(
            if (look.id == "gold") Color.parseColor("#D4AF37") else Color.WHITE
        )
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
         * Every look uses a luminance-to-accent duotone ramp, never
         * a plain color filter: setColorFilter(accent) is SRC_ATOP,
         * which replaces the RGB of every opaque pixel, so modern
         * adaptive icons all became identical solid accent blocks
         * in every non-gold look.
         */
        fun styleIcon(
            icon: ImageView,
            look: ThemeRotation.LookTheme,
            iconName: String?
        ) {
            val density = icon.resources.displayMetrics.density
            val accent = Color.parseColor(look.accentHex)
            icon.colorFilter = ColorMatrixColorFilter(duotoneMatrix(accent))
            icon.background = when {
                look.id == "gold" -> GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 12f * density
                    setColor(Color.BLACK)
                    setStroke((1f * density).toInt().coerceAtLeast(1), accent)
                }
                look.iconStyle == ThemeRotation.IconStyle.ROUND ->
                    tileBackground(12f * density)
                look.iconStyle == ThemeRotation.IconStyle.SQUARE ->
                    tileBackground(0f)
                else -> null // OUTLINE / FILLED: no tile
            }
            // An applied icon hint/suggestion shapes the tile; the
            // look still owns the colors. Null changes nothing.
            when (iconName) {
                "Round Icons" -> icon.background = tileBackground(12f * density)
                "Square Icons" -> icon.background = tileBackground(0f)
                "Outline Icons" -> icon.background = null
            }
            // Clip the icon itself to the tile shape; a background
            // alone sits behind the opaque icon and never shows.
            icon.clipToOutline = icon.background != null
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

        private fun tileBackground(cornerRadiusPx: Float): GradientDrawable =
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = cornerRadiusPx
                setColor(Color.parseColor("#161616"))
            }
    }
}
