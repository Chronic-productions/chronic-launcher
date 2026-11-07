package com.chronicproductions.launcher

import android.content.Context
import android.content.pm.ResolveInfo
import android.graphics.Color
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
    private val onAppClicked: (ResolveInfo) -> Unit
) : RecyclerView.Adapter<AppAdapter.AppViewHolder>() {

    class AppViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.appIcon)
        val label: TextView = view.findViewById(R.id.appLabel)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_app, parent, false)
        return AppViewHolder(view)
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        val app = apps[position]
        val pm = context.packageManager
        holder.icon.setImageDrawable(app.loadIcon(pm))
        applyIconStyle(holder.icon, look)
        holder.label.text = app.loadLabel(pm)
        holder.itemView.setOnClickListener { onAppClicked(app) }
    }

    override fun getItemCount(): Int = apps.size

    private fun applyIconStyle(icon: ImageView, look: ThemeRotation.LookTheme) {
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
