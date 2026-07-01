package com.infinityplayer.ui.main

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.infinityplayer.InfinityApp
import com.infinityplayer.R
import com.infinityplayer.data.model.Channel
import com.infinityplayer.data.model.StreamType
import com.infinityplayer.databinding.FragmentChannelsBinding
import com.infinityplayer.ui.common.ChannelAdapter
import com.infinityplayer.ui.player.PlayerActivity

/** Fragment de histórico de reprodução */
class HistoryFragment : Fragment() {
    private var _binding: FragmentChannelsBinding? = null
    private val binding get() = _binding!!
    private val app get() = requireActivity().application as InfinityApp

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentChannelsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.categoryPanel.visibility = View.GONE
        binding.swipeRefresh.isEnabled = false

        val profileId = app.profileManager.activeProfileId
        val entries = app.historyManager.getAll(profileId)

        if (entries.isEmpty()) {
            binding.emptyState.text = getString(R.string.history_empty)
            binding.emptyState.visibility = View.VISIBLE
            return
        }

        val channels = entries.filter { it.contentType == StreamType.LIVE }.map {
            Channel(id = it.contentId, name = it.name, url = it.url, logo = it.logo)
        }

        val adapter = ChannelAdapter { ch ->
            app.channelListCache = channels
            startActivity(Intent(requireContext(), PlayerActivity::class.java).apply {
                putExtra(PlayerActivity.EXTRA_CHANNEL, ch)
            })
        }
        binding.rvChannels.layoutManager = LinearLayoutManager(requireContext())
        binding.rvChannels.adapter = adapter
        adapter.submitList(channels)
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
