package com.infinityplayer.ui.login

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.infinityplayer.R
import com.infinityplayer.data.model.Profile
import com.infinityplayer.data.model.ProfileType

/** Adapter de perfis horizontais na tela de login */
class ProfileAdapter(
    private val profiles: List<Profile>,
    private val onClick: (Profile) -> Unit
) : RecyclerView.Adapter<ProfileAdapter.VH>() {

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        val name: TextView = view.findViewById(R.id.profileName)
        val type: TextView = view.findViewById(R.id.profileType)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = VH(
        LayoutInflater.from(parent.context).inflate(R.layout.item_profile, parent, false)
    )

    override fun getItemCount() = profiles.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val p = profiles[position]
        holder.name.text = p.name
        holder.type.text = when (p.type) {
            ProfileType.M3U -> "M3U"
            ProfileType.XTREAM -> "Xtream"
            ProfileType.STALKER -> "Stalker"
        }
        holder.itemView.setOnClickListener { onClick(p) }
    }
}
