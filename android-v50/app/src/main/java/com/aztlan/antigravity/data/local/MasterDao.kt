package com.aztlan.antigravity.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MasterDao {
    @Insert
    suspend fun insertTelemetry(log: TelemetryEntity)

    @Query("SELECT * FROM telemetry_logs ORDER BY timestamp DESC LIMIT 100")
    fun getRecentTelemetry(): Flow<List<TelemetryEntity>>

    @Insert
    suspend fun insertChat(chat: ChatEntity)

    @Query("SELECT * FROM chat_history ORDER BY timestamp ASC")
    fun getAllChats(): Flow<List<ChatEntity>>
}
