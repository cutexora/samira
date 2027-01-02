package com.sia.assistant.presentation.ui.main

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.sia.assistant.R
import com.sia.assistant.network.DeepSeekClient

sealed class SessionRow {
    data class Header(val label: String) : SessionRow()
    data class Item(val session: DeepSeekClient.DsSession) : SessionRow()
}

class SessionAdapter(
    private val onClick: (DeepSeekClient.DsSession) -> Unit
) : ListAdapter<SessionRow, RecyclerView.ViewHolder>(DIFF) {

    override fun getItemViewType(position: Int): Int =
        when (getItem(position)) {
            is SessionRow.Header -> TYPE_HEADER
            is SessionRow.Item -> TYPE_ITEM
        }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            HeaderVH(inflater.inflate(R.layout.item_session_header, parent, false))
        } else {
            ItemVH(inflater.inflate(R.layout.item_session, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is SessionRow.Header -> (holder as HeaderVH).bind(row)
            is SessionRow.Item -> (holder as ItemVH).bind(row.session)
        }
    }

    class HeaderVH(view: View) : RecyclerView.ViewHolder(view) {
        private val label: TextView = view.findViewById(R.id.session_header)
        fun bind(row: SessionRow.Header) {
            label.text = row.label
        }
    }

    inner class ItemVH(view: View) : RecyclerView.ViewHolder(view) {
        private val title: TextView = view.findViewById(R.id.session_title)

        init {
            view.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    val row = getItem(pos)
                    if (row is SessionRow.Item) onClick(row.session)
                }
            }
        }

        fun bind(session: DeepSeekClient.DsSession) {
            title.text = session.title.ifBlank { "New chat" }
        }
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_ITEM = 1

        val DIFF = object : DiffUtil.ItemCallback<SessionRow>() {
            override fun areItemsTheSame(oldItem: SessionRow, newItem: SessionRow): Boolean =
                when {
                    oldItem is SessionRow.Header && newItem is SessionRow.Header -> oldItem.label == newItem.label
                    oldItem is SessionRow.Item && newItem is SessionRow.Item -> oldItem.session.id == newItem.session.id
                    else -> false
                }

            override fun areContentsTheSame(oldItem: SessionRow, newItem: SessionRow): Boolean =
                oldItem == newItem
        }
    }
}
