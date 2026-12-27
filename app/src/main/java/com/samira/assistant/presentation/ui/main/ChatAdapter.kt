package com.samira.assistant.presentation.ui.main

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.samira.assistant.R
import com.samira.assistant.domain.model.ChatItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ChatAdapter(
    private val onSpeakClick: (String) -> Unit
) : ListAdapter<ChatItem, ChatAdapter.VH>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_chat, parent, false)
        return VH(view, onSpeakClick)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(getItem(position))
    }

    class VH(
        view: View,
        private val onSpeakClick: (String) -> Unit
    ) : RecyclerView.ViewHolder(view) {
        private val userContainer: LinearLayout = view.findViewById(R.id.user_container)
        private val userText: TextView = view.findViewById(R.id.user_text)
        private val userTime: TextView = view.findViewById(R.id.user_time)

        private val aiContainer: LinearLayout = view.findViewById(R.id.ai_container)
        private val aiText: TextView = view.findViewById(R.id.ai_text)
        private val aiTime: TextView = view.findViewById(R.id.ai_time)
        private val btnCopy: ImageButton = view.findViewById(R.id.btn_copy)
        private val btnSpeak: ImageButton = view.findViewById(R.id.btn_speak)

        private val timeFormat = SimpleDateFormat("hh:mm a", Locale.getDefault())

        fun bind(item: ChatItem) {
            val formattedTime = timeFormat.format(Date(item.timestamp))
            if (item.role == "user") {
                userContainer.visibility = View.VISIBLE
                aiContainer.visibility = View.GONE
                userText.text = item.content
                userTime.text = formattedTime
            } else {
                userContainer.visibility = View.GONE
                aiContainer.visibility = View.VISIBLE
                aiText.text = item.content
                aiTime.text = formattedTime

                btnCopy.setOnClickListener { v ->
                    val ctx = v.context
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("SAMIRA", item.content))
                    Toast.makeText(ctx, ctx.getString(R.string.copied_toast), Toast.LENGTH_SHORT).show()
                }
                btnSpeak.setOnClickListener {
                    onSpeakClick(item.content)
                }
            }
        }
    }

    companion object {
        val DIFF = object : DiffUtil.ItemCallback<ChatItem>() {
            override fun areItemsTheSame(oldItem: ChatItem, newItem: ChatItem): Boolean =
                oldItem.id == newItem.id && oldItem.role == newItem.role && oldItem.timestamp == newItem.timestamp

            override fun areContentsTheSame(oldItem: ChatItem, newItem: ChatItem): Boolean =
                oldItem == newItem
        }
    }
}
