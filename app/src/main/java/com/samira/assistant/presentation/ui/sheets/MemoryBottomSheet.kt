package com.samira.assistant.presentation.ui.sheets

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.samira.assistant.R
import com.samira.assistant.data.repository.AppRepository

class MemoryBottomSheet : BottomSheetDialogFragment() {

    private lateinit var repository: AppRepository
    private lateinit var listContainer: LinearLayout
    private lateinit var emptyView: TextView

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.sheet_memory, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        repository = AppRepository.getInstance(requireContext())

        val keyInput = view.findViewById<TextInputEditText>(R.id.memory_key_input)
        val valueInput = view.findViewById<TextInputEditText>(R.id.memory_value_input)
        val addBtn = view.findViewById<MaterialButton>(R.id.btn_add_memory)
        listContainer = view.findViewById(R.id.memory_list_container)
        emptyView = view.findViewById(R.id.memory_empty)

        addBtn.setOnClickListener {
            val key = keyInput.text?.toString()?.trim().orEmpty()
            val value = valueInput.text?.toString()?.trim().orEmpty()
            if (key.isEmpty() || value.isEmpty()) return@setOnClickListener
            repository.saveMemory(key, value)
            keyInput.setText("")
            valueInput.setText("")
            renderMemories()
        }

        renderMemories()
    }

    private fun renderMemories() {
        listContainer.removeAllViews()
        val memories = repository.getAllMemory()
        emptyView.visibility = if (memories.isEmpty()) View.VISIBLE else View.GONE

        val inflater = LayoutInflater.from(requireContext())
        for ((key, value) in memories) {
            val row = inflater.inflate(R.layout.item_sheet_row, listContainer, false)
            row.findViewById<TextView>(R.id.row_title).text = key
            row.findViewById<TextView>(R.id.row_subtitle).text = value
            row.findViewById<ImageButton>(R.id.row_delete).setOnClickListener {
                repository.deleteMemory(key)
                renderMemories()
            }
            listContainer.addView(row)
        }
    }
}
