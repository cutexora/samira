package com.samira.assistant.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.samira.assistant.data.dao.AppDao.ChatDao
import com.samira.assistant.data.dao.AppDao.ActionDao
import com.samira.assistant.data.dao.AppDao.MemoryDao
import com.samira.assistant.data.dao.AppDao.ReminderDao
import com.samira.assistant.data.dao.AppDao.SettingDao
import com.samira.assistant.data.model.ChatMessageEntity
import com.samira.assistant.data.model.DeviceActionEntity
import com.samira.assistant.data.model.MemoryEntity
import com.samira.assistant.data.model.ReminderEntity
import com.samira.assistant.data.model.SettingEntity

@Database(
    entities = [
        ChatMessageEntity::class,
        MemoryEntity::class,
        ReminderEntity::class,
        DeviceActionEntity::class,
        SettingEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun chatDao(): ChatDao
    abstract fun memoryDao(): MemoryDao
    abstract fun reminderDao(): ReminderDao
    abstract fun actionDao(): ActionDao
    abstract fun settingDao(): SettingDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "samira_db"
                )
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }

        fun destroyInstance() {
            INSTANCE = null
        }
    }
}
