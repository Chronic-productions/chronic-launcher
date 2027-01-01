package com.chronicproductions.launcher

import android.content.Context
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

/**
 * Home grid: colored folder tiles first (mini app icons inside each
 * folder's own color, like JP's phone layout), then loose apps with
 * the gold-on-black treatment. Tap a folder to open it, long-press a
 * folder to rename/create, long-press an app to move it to a folder.
 */
class HomeAdapter(
    private val context: Context,
    private val folders: List<Pair<Folders.Folder, List<ResolveInfo>>>,
    private val looseApps: List<ResolveInfo>,
    private val look: ThemeRotation.LookTheme,
    private val onAppClicked: (ResolveInfo) -> Unit,
    private val onAppLongClicked: (ResolveInfo) -> Unit,
    private val onFolderClicked: (Folders.Folder, List<ResolveInfo>) -> Unit,
    private val onFolderLongClicked: (Folders.Folder) -> Unit,
    private val fontName: String? = null,
    private val iconName: String? = null
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private class FolderHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tile: View = view.findViewById(R.id.folderTile)
        val miniIcons: GridLayout = view.findViewById(R.id.folderMiniIcons)
        val label: TextView = view.findViewById(R.id.folderLabel)
    }

    private class AppHolder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.appIcon)
        val label: TextView = view.findViewById(R.id.appLabel)
    }

    override fun getItemViewType(position: Int): Int =
        if (position < folders.size) TYPE_FOLDER else TYPE_APP

    override fun getItemCount(): Int = folders.size + looseApps.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_FOLDER) {
            FolderHolder(inflater.inflate(R.layout.item_folder, parent, false))
        } else {
            AppHolder(inflater.inflate(R.layout.item_app, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (holder is FolderHolder) {
            val (folder, apps) = folders[position]
            holder.label.text = folder.name
            holder.label.typeface = AppAdapter.typefaceFor(fontName)
            holder.tile.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 28f
                setColor(Color.parseColor(folder.colorHex))
            }
            // Mini icons of the first apps inside, real colors so the
            // folder contents are recognizable at a glance.
            holder.miniIcons.removeAllViews()
            val miniSize = (20 * context.resources.displayMetrics.density).toInt()
            apps.take(4).forEach { app ->
                val mini = ImageView(context).apply {
                    layoutParams = GridLayout.LayoutParams().apply {
                        width = miniSize
                        height = miniSize
                        setMargins(2, 2, 2, 2)
                    }
                    setImageDrawable(app.loadIcon(context.packageManager))
                }
                holder.miniIcons.addView(mini)
            }
            holder.itemView.setOnClickListener { onFolderClicked(folder, apps) }
            holder.itemView.setOnLongClickListener {
                onFolderLongClicked(folder)
                true
            }
        } else if (holder is AppHolder) {
            val app = looseApps[position - folders.size]
            val pm = context.packageManager
            holder.icon.setImageDrawable(app.loadIcon(pm))
            // Reuse the gold-on-black (or current look) icon treatment.
            AppAdapter(
                context, listOf(app), look, onAppClicked,
                fontName = fontName, iconName = iconName
            ).applyIconStylePublic(holder.icon)
            holder.label.text = app.loadLabel(pm)
            holder.label.typeface = AppAdapter.typefaceFor(fontName)
            holder.label.setTextColor(
                if (look.id == "gold") Color.parseColor("#D4AF37") else Color.WHITE
            )
            holder.itemView.setOnClickListener { onAppClicked(app) }
            holder.itemView.setOnLongClickListener {
                onAppLongClicked(app)
                true
            }
        }
    }

    companion object {
        private const val TYPE_FOLDER = 0
        private const val TYPE_APP = 1
    }
}
