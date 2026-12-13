package com.nmp.droid.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.nmp.droid.R
import com.nmp.droid.data.MediaEntry
import com.nmp.droid.databinding.ItemQueueBinding

class QueueAdapter(
    private val onClick: (Int) -> Unit,
    private val onRemove: (Int) -> Unit
) : RecyclerView.Adapter<QueueAdapter.ViewHolder>() {

    private val items = ArrayList<MediaEntry>()

    fun submit(newItems: List<MediaEntry>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    fun move(from: Int, to: Int) {
        if (from !in items.indices || to !in items.indices) return
        items.add(to, items.removeAt(from))
        notifyItemMoved(from, to)
        for (i in 0 until itemCount) {
            notifyItemChanged(i)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemQueueBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position], position)
    }

    override fun getItemCount(): Int = items.size

    inner class ViewHolder(
        private val binding: ItemQueueBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(entry: MediaEntry, index: Int) {
            binding.title.text = entry.title
            val duration = entry.formattedDuration()
            binding.subtitle.text = if (duration.isEmpty()) {
                binding.root.context.getString(
                    if (entry.isVideo) R.string.kind_video else R.string.kind_audio
                )
            } else {
                duration
            }
            binding.position.text = (index + 1).toString()
            binding.root.setOnClickListener { onClick(index) }
            binding.removeButton.setOnClickListener { onRemove(index) }
        }
    }
}
