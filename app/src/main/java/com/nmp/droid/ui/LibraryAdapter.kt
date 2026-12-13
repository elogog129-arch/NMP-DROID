package com.nmp.droid.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.nmp.droid.R
import com.nmp.droid.data.MediaEntry
import com.nmp.droid.databinding.ItemMediaBinding

class LibraryAdapter(
    private val onClick: (MediaEntry) -> Unit,
    private val onLongClick: (MediaEntry) -> Unit
) : RecyclerView.Adapter<LibraryAdapter.ViewHolder>() {

    private val items = ArrayList<MediaEntry>()

    fun submit(newItems: List<MediaEntry>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemMediaBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class ViewHolder(
        private val binding: ItemMediaBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(entry: MediaEntry) {
            binding.title.text = entry.title
            val duration = entry.formattedDuration()
            binding.subtitle.text = if (duration.isEmpty()) {
                binding.root.context.getString(
                    if (entry.isVideo) R.string.kind_video else R.string.kind_audio
                )
            } else {
                binding.root.context.getString(
                    if (entry.isVideo) R.string.video_duration else R.string.audio_duration,
                    duration
                )
            }
            binding.icon.setImageResource(
                if (entry.isVideo) R.drawable.ic_video else R.drawable.ic_audio
            )
            binding.root.setOnClickListener { onClick(entry) }
            binding.root.setOnLongClickListener {
                onLongClick(entry)
                true
            }
        }
    }
}
