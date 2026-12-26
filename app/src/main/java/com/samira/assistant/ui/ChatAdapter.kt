package com.samira.assistant.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.samira.assistant.R
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView

class ChatAdapter : ListAdapter<ChatUi, ChatAdapter.VH>(DIFF) {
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
        fun bind(item: ChatUi) {
            bubble.text = item.text
            sender.text = if (item.isUser) "You" else "SAMIRA"
            bubble.setBackgroundResource(
                if (item.isUser) R.drawable.bubble_user else R.drawable.bubble_ai
            )
        }
    }

    companion object {
        val DIFF = object : DiffUtil.ItemCallback<ChatUi>() {
            override fun areItemsTheSame(a: ChatUi, b: ChatUi) = a.text == b.text && a.isUser == b.isUser
            override fun areContentsTheSame(a: ChatUi, b: ChatUi) = a == b
        }
    }
}
