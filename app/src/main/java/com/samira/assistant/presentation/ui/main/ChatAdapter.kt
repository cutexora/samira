package com.samira.assistant.presentation.ui.main

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import com.samira.assistant.R
import com.samira.assistant.domain.model.ChatItem
import androidx.recyclerview.widget.RecyclerView

class ChatAdapter : ListAdapter<ChatItem, ChatAdapter.VH>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_chat, parent, false)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(getItem(position))
    }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        private val bubble: TextView = view.findViewById(R.id.bubbleText)
        private val sender: TextView = view.findViewById(R.id.sender)
        private val time: TextView = view.findViewById(R.id.time)

        fun bind(item: ChatItem) {
            bubble.text = item.content
            sender.text = if (item.role == "user") "You" else "SAMIRA"
            val date = java.text.SimpleDateFormat("hh:mm a", java.util.Locale.getDefault())
                .format(java.util.Date(item.timestamp))
            time.text = date
            val bubbleBg = if (item.role == "user") R.drawable.bubble_user else R.drawable.bubble_ai
            bubble.setBackgroundResource(bubbleBg)
            val params = itemView.layoutParams as androidx.constraintlayout.widget.ConstraintLayout.LayoutParams
            if (item.role == "user") {
                params.endToStart = 0
                params.startToStart = android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                params.horizontalBias = 0.7f
            } else {
                params.startToStart = 0
                params.endToEnd = android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                params.horizontalBias = 0.3f
            }
            itemView.layoutParams = params
        }
    }

    companion object {
        val DIFF = object : DiffUtil.ItemCallback<ChatItem>() {
            override fun areItemsTheSame(oldItem: ChatItem, newItem: ChatItem): Boolean =
                oldItem.id == newItem.id && oldItem.role == newItem.role
            override fun areContentsTheSame(oldItem: ChatItem, newItem: ChatItem): Boolean =
                oldItem == newItem
        }
    }
}
