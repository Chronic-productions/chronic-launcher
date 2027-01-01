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
    private val iconName: String? = null,
    // Grid span: at 5 columns the fixed 56dp folder tile clipped
    // on ~360dp-wide phones, so the tile shrinks with the span.
    private val span: Int = 4
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val labelCache = mutableMapOf<String, CharSequence>()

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
            val density = context.resources.displayMetrics.density
            val tileDp = if (span >= 5) 44 else 56
            holder.tile.layoutParams = holder.tile.layoutParams.apply {
                width = (tileDp * density).toInt()
                height = (tileDp * density).toInt()
            }
            // Detailed folder tile: gradient in the folder's own
            // color, light glow stroke, top shine — mini icons
            // inside keep their real colors.
            val folderColor = Color.parseColor(folder.colorHex)
            val folderDark = Color.rgb(
                (Color.red(folderColor) * 0.45f).toInt(),
                (Color.green(folderColor) * 0.45f).toInt(),
                (Color.blue(folderColor) * 0.45f).toInt()
            )
            val folderLight = Color.rgb(
                (Color.red(folderColor) + (255 - Color.red(folderColor)) * 0.45f).toInt(),
                (Color.green(folderColor) + (255 - Color.green(folderColor)) * 0.45f).toInt(),
                (Color.blue(folderColor) + (255 - Color.blue(folderColor)) * 0.45f).toInt()
            )
            holder.tile.background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(folderColor, folderDark)
            ).apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 14f * density
                setStroke((1.2f * density).toInt().coerceAtLeast(1), folderLight)
            }
            holder.tile.foreground = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.argb(56, 255, 255, 255),
                    Color.TRANSPARENT,
                    Color.argb(90, 0, 0, 0)
                )
            ).apply { cornerRadius = 14f * density }
            holder.tile.clipToOutline = true
            // Mini icons of the first apps inside, real colors so the
            // folder contents are recognizable at a glance.
            holder.miniIcons.removeAllViews()
            // 5-column: 44dp tile - 12dp padding = 32dp inside;
            // two 16dp minis + margins (36dp) clipped. 14dp fits.
            val miniSize = ((if (span >= 5) 14 else 20) * density).toInt()
            val miniMargin = (1 * density).toInt()
            apps.take(4).forEach { app ->
                val mini = ImageView(context).apply {
                    layoutParams = GridLayout.LayoutParams().apply {
                        width = miniSize
                        height = miniSize
                        setMargins(miniMargin, miniMargin, miniMargin, miniMargin)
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
            AppAdapter.styleIcon(holder.icon, look, iconName)
            holder.label.text = labelCache.getOrPut(app.activityInfo.packageName) {
                app.loadLabel(pm)
            }
            holder.label.typeface = AppAdapter.typefaceFor(fontName)
            holder.label.setTextColor(AppAdapter.labelColor(look))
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
