package com.infinityplayer.ui.main

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.infinityplayer.R

/** Adapter da sidebar de categorias */
class CategoryAdapter(
    private val onClick: (String) -> Unit
) : RecyclerView.Adapter<CategoryAdapter.VH>() {

    private var items: List<String> = emptyList()
    private var selectedIndex = 0

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        val label: TextView = view.findViewById(R.id.categoryLabel)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = VH(
        LayoutInflater.from(parent.context).inflate(R.layout.item_category, parent, false)
    )

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val cat = items[position]
        holder.label.text = cat
        val selected = position == selectedIndex
        holder.label.setTextColor(
            ContextCompat.getColor(
                holder.itemView.context,
                if (selected) R.color.bg_main else R.color.text_secondary
            )
        )
        holder.itemView.setBackgroundResource(
            if (selected) R.drawable.bg_category_chip_selected else R.drawable.bg_category_chip
        )
        holder.itemView.setOnClickListener {
            val prev = selectedIndex
            selectedIndex = position
            notifyItemChanged(prev)
            notifyItemChanged(position)
            onClick(cat)
        }
    }

    fun submitList(list: List<String>) {
        items = list
        notifyDataSetChanged()
    }
}
