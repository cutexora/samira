package com.samira.assistant.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: ChatMessageEntity): Long

    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC")
    fun getAll(): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages ORDER BY timestamp DESC LIMIT 50")
    suspend fun getRecent(): List<ChatMessageEntity>

    @Query("DELETE FROM chat_messages")
    suspend fun clearAll()

    @Transaction
    suspend fun insertUserAndReply(userText: String, assistantText: String) {
        insert(ChatMessageEntity(role = "user", content = userText, timestamp = System.currentTimeMillis()))
        insert(ChatMessageEntity(role = "assistant", content = assistantText, timestamp = System.currentTimeMillis() + 1))
    }
}

@Dao
interface MemoryDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(memory: MemoryEntity)

    @Query("SELECT * FROM user_memory ORDER BY key ASC")
    suspend fun getAll(): List<MemoryEntity>

    @Query("SELECT value FROM user_memory WHERE key = :key")
    suspend fun getValue(key: String): String?

    @Query("DELETE FROM user_memory WHERE key = :key")
    suspend fun delete(key: String)

    @Query("DELETE FROM user_memory")
    suspend fun clearAll()
}

@Dao
interface ReminderDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(reminder: ReminderEntity): Long

    @Query("SELECT * FROM reminders WHERE isCompleted = 0 ORDER BY scheduledAt ASC")
    fun getPending(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders ORDER BY createdAt DESC")
    suspend fun getAll(): List<ReminderEntity>

    @Query("UPDATE reminders SET isCompleted = 1 WHERE id = :id")
    suspend fun markCompleted(id: Long)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface ActionDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(action: DeviceActionEntity): Long

    @Query("SELECT * FROM device_actions ORDER BY executedAt DESC LIMIT 50")
    suspend fun getRecent(): List<DeviceActionEntity>

    @Query("UPDATE device_actions SET status = 'success' WHERE id = :id")
    suspend fun markSuccess(id: Long)

    @Query("UPDATE device_actions SET status = 'failed' WHERE id = :id")
    suspend fun markFailed(id: Long)
}

@Dao
interface SettingDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(setting: SettingEntity)

    @Query("SELECT value FROM app_settings WHERE key = :key")
    suspend fun getValue(key: String): String?

    @Query("DELETE FROM app_settings WHERE key = :key")
    suspend fun delete(key: String)
}
