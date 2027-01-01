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
 * The current look (see ThemeRotation) styles the icons: outline looks
 * stay monochrome gray, other looks tint the icon with the accent color,
 * and round/square looks put the icon on a matching tile.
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
    private val iconName: String? = null
) : RecyclerView.Adapter<AppAdapter.AppViewHolder>() {

    class AppViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.appIcon)
        val label: TextView = view.findViewById(R.id.appLabel)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(if (dock) R.layout.item_dock else R.layout.item_app, parent, false)
        return AppViewHolder(view)
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        val app = apps[position]
        val pm = context.packageManager
        holder.icon.setImageDrawable(app.loadIcon(pm))
        applyIconStyle(holder.icon, look)
        holder.label.text = app.loadLabel(pm)
        holder.label.typeface = typefaceFor(fontName)
        holder.label.setTextColor(
            if (look.id == "gold") Color.parseColor("#D4AF37") else Color.WHITE
        )
        holder.itemView.setOnClickListener { onAppClicked(app) }
        holder.itemView.setOnLongClickListener {
            onAppLongClicked?.invoke(app)
            onAppLongClicked != null
        }
    }

    override fun getItemCount(): Int = apps.size

    /** Shared with HomeAdapter for loose apps on the home grid. */
    fun applyIconStylePublic(icon: ImageView) = applyIconStyle(icon, look)

    companion object {
        /** Label typeface for the applied font hint/suggestion. */
        fun typefaceFor(fontName: String?): Typeface = when (fontName) {
            "Condensed" -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
            "Bold Sans" -> Typeface.DEFAULT_BOLD
            "Mono Clock" -> Typeface.MONOSPACE
            "Rounded Sans" -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
            else -> Typeface.DEFAULT
        }
    }

    private fun applyIconStyle(icon: ImageView, look: ThemeRotation.LookTheme) {
        applyLookIconStyle(icon, look)
        // An applied icon hint/suggestion shapes the tile; the look
        // still owns the colors. Null (never applied) changes nothing.
        when (iconName) {
            "Round Icons" -> icon.background = tileBackground(cornerRadius = 24f)
            "Square Icons" -> icon.background = tileBackground(cornerRadius = 0f)
            "Outline Icons" -> icon.background = null
        }
    }

    private fun applyLookIconStyle(icon: ImageView, look: ThemeRotation.LookTheme) {
        if (look.id == "gold") {
            // Gold-on-black duotone: keep the icon's shading (so apps stay
            // recognizable) but map it onto a black-to-gold ramp.
            val lum = floatArrayOf(0.299f, 0.587f, 0.114f)
            val gold = floatArrayOf(0.831f, 0.686f, 0.216f) // #D4AF37
            val matrix = ColorMatrix(
                floatArrayOf(
                    lum[0] * gold[0], lum[1] * gold[0], lum[2] * gold[0], 0f, 0f,
                    lum[0] * gold[1], lum[1] * gold[1], lum[2] * gold[1], 0f, 0f,
                    lum[0] * gold[2], lum[1] * gold[2], lum[2] * gold[2], 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            icon.colorFilter = ColorMatrixColorFilter(matrix)
            icon.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 24f
                setColor(Color.BLACK)
                setStroke(2, Color.parseColor("#D4AF37"))
            }
            return
        }
        val accent = Color.parseColor(look.accentHex)
        when (look.iconStyle) {
            ThemeRotation.IconStyle.OUTLINE -> {
                icon.setColorFilter(Color.parseColor("#9A9A9A"))
                icon.background = null
            }
            ThemeRotation.IconStyle.FILLED -> {
                icon.setColorFilter(accent)
                icon.background = null
            }
            ThemeRotation.IconStyle.ROUND -> {
                icon.setColorFilter(accent)
                icon.background = tileBackground(cornerRadius = 24f)
            }
            ThemeRotation.IconStyle.SQUARE -> {
                icon.setColorFilter(accent)
                icon.background = tileBackground(cornerRadius = 0f)
            }
        }
    }

    private fun tileBackground(cornerRadius: Float): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            this.cornerRadius = cornerRadius
            setColor(Color.parseColor("#161616"))
        }
}
