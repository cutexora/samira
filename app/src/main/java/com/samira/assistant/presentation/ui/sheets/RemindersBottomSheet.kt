package com.samira.assistant.presentation.ui.sheets

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.textfield.TextInputEditText
import com.samira.assistant.R
import com.samira.assistant.data.repository.AppRepository
import com.samira.assistant.service.notification.ReminderReceiver
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class RemindersBottomSheet : BottomSheetDialogFragment() {

    private lateinit var repository: AppRepository
    private lateinit var listContainer: LinearLayout
    private lateinit var emptyView: TextView
    private val dateFormat = SimpleDateFormat("EEE, dd MMM · hh:mm a", Locale.getDefault())

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.sheet_reminders, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        repository = AppRepository.getInstance(requireContext())

        val titleInput = view.findViewById<TextInputEditText>(R.id.reminder_title_input)
        val chip15m = view.findViewById<Chip>(R.id.chip_15m)
        val chip1h = view.findViewById<Chip>(R.id.chip_1h)
        val addBtn = view.findViewById<MaterialButton>(R.id.btn_add_reminder)
        listContainer = view.findViewById(R.id.reminders_list_container)
        emptyView = view.findViewById(R.id.reminders_empty)

        addBtn.setOnClickListener {
            val title = titleInput.text?.toString()?.trim().orEmpty()
            if (title.isEmpty()) return@setOnClickListener

            val triggerAt = when {
                chip15m.isChecked -> System.currentTimeMillis() + 15 * 60 * 1000L
                chip1h.isChecked -> System.currentTimeMillis() + 60 * 60 * 1000L
                else -> Calendar.getInstance().apply {
                    add(Calendar.DAY_OF_YEAR, 1)
                    set(Calendar.HOUR_OF_DAY, 9)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                }.timeInMillis
            }

            val id = repository.saveReminder(title, triggerAt)
            scheduleAlarm(requireContext(), id, title, triggerAt)
            titleInput.setText("")
            Toast.makeText(requireContext(), R.string.reminder_set, Toast.LENGTH_SHORT).show()
            renderReminders()
        }

        renderReminders()
    }

    private fun renderReminders() {
        listContainer.removeAllViews()
        val reminders = repository.getPendingReminders()
        emptyView.visibility = if (reminders.isEmpty()) View.VISIBLE else View.GONE

        val inflater = LayoutInflater.from(requireContext())
        for (item in reminders) {
            val id = item["id"]?.toString()?.toLongOrNull() ?: continue
            val title = item["title"]?.toString().orEmpty()
            val at = (item["at"] as? Number)?.toLong() ?: 0L

            val row = inflater.inflate(R.layout.item_sheet_row, listContainer, false)
            row.findViewById<TextView>(R.id.row_title).text = title
            row.findViewById<TextView>(R.id.row_subtitle).text =
                if (at > 0L) dateFormat.format(Date(at)) else ""
            row.findViewById<ImageButton>(R.id.row_delete).setOnClickListener {
                repository.deleteReminder(id)
                cancelAlarm(requireContext(), id)
                renderReminders()
            }
            listContainer.addView(row)
        }
    }

    private fun scheduleAlarm(context: Context, id: Long, title: String, triggerAt: Long) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = "com.samira.assistant.REMINDER_TRIGGER"
            putExtra(ReminderReceiver.EXTRA_TITLE, title)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            (id % Int.MAX_VALUE).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
    }

    private fun cancelAlarm(context: Context, id: Long) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = "com.samira.assistant.REMINDER_TRIGGER"
        }
        val pi = PendingIntent.getBroadcast(
            context,
            (id % Int.MAX_VALUE).toInt(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) am.cancel(pi)
    }
}
