package com.infinityplayer.ui.common

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions
import com.infinityplayer.R
import com.infinityplayer.data.model.Channel

/** Adapter do grid de canais — espelho do ChannelCard do Kivy */
class ChannelAdapter(
    private val onClick: (Channel) -> Unit
) : ListAdapter<Channel, ChannelAdapter.VH>(DIFF) {

    private var selectedChannelId: String = ""

    /** Marca o canal com mini player ativo (borda dourada no grid) */
    fun setSelectedChannel(id: String) {
        val prev = currentList.indexOfFirst { it.id == selectedChannelId }
        selectedChannelId = id
        val next = currentList.indexOfFirst { it.id == id }
        if (prev >= 0) notifyItemChanged(prev)
        if (next >= 0) notifyItemChanged(next)
    }

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        val logoArea: View = view.findViewById(R.id.logoArea)
        val logo: ImageView = view.findViewById(R.id.channelLogo)
        val initials: TextView = view.findViewById(R.id.channelInitials)
        val name: TextView = view.findViewById(R.id.channelName)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = VH(
        LayoutInflater.from(parent.context).inflate(R.layout.item_channel, parent, false)
    )

    override fun onBindViewHolder(holder: VH, position: Int) {
        val ch = getItem(position)

        holder.name.text = ch.name
        holder.itemView.isSelected = ch.id == selectedChannelId
        holder.itemView.setOnClickListener { onClick(ch) }

        if (ch.logo.isNotEmpty()) {
            holder.logo.visibility = View.VISIBLE
            holder.initials.visibility = View.GONE
            Glide.with(holder.itemView)
                .load(ch.logo)
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .override(120, 120)
                .placeholder(R.drawable.bg_card)
                .error(R.drawable.bg_card)
                .transition(DrawableTransitionOptions.withCrossFade(150))
                .into(holder.logo)
        } else {
            holder.logo.visibility = View.GONE
            holder.initials.visibility = View.VISIBLE
            holder.initials.text = ch.name.take(2).uppercase()
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<Channel>() {
            override fun areItemsTheSame(a: Channel, b: Channel) = a.id == b.id
            override fun areContentsTheSame(a: Channel, b: Channel) = a == b
        }
    }
}
