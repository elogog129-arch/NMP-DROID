package com.nmp.droid.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.nmp.droid.R
import com.nmp.droid.data.MediaEntry
import com.nmp.droid.databinding.ItemQueueSheetBinding

class QueueSheetAdapter(
    private val onClick: (Int) -> Unit
) : RecyclerView.Adapter<QueueSheetAdapter.ViewHolder>() {

    private val items = ArrayList<MediaEntry>()
    private var currentIndex = -1

    fun submit(newItems: List<MediaEntry>, current: Int) {
        items.clear()
        items.addAll(newItems)
        currentIndex = current
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemQueueSheetBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position], position)
    }

    override fun getItemCount(): Int = items.size

    inner class ViewHolder(
        private val binding: ItemQueueSheetBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(entry: MediaEntry, index: Int) {
            val context = binding.root.context
            binding.title.text = entry.title
            binding.title.setTextColor(
                ContextCompat.getColor(
                    context,
                    if (index == currentIndex) R.color.osd_accent else R.color.osd_text
                )
            )
            binding.root.setOnClickListener { onClick(index) }
        }
    }
}
