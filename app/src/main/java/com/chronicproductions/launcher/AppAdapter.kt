package com.chronicproductions.launcher

import android.content.Context
import android.content.pm.ResolveInfo
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

/** App grid / dock adapter: icon + label, tap to launch. */
class AppAdapter(
    private val context: Context,
    private val apps: List<ResolveInfo>,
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
        holder.label.text = app.loadLabel(pm)
        holder.itemView.setOnClickListener { onAppClicked(app) }
    }

    override fun getItemCount(): Int = apps.size
}
