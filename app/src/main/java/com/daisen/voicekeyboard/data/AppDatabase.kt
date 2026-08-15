package com.daisen.voicekeyboard.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Upsert
import com.daisen.voicekeyboard.domain.ProviderType
import kotlinx.coroutines.flow.Flow

@Dao
interface ProviderConfigDao {
    @Query("SELECT * FROM provider_configs WHERE enabled = 1 ORDER BY displayName")
    fun observeEnabled(): Flow<List<ProviderConfig>>
    @Query("SELECT * FROM provider_configs WHERE id = :id LIMIT 1")
    suspend fun get(id: String): ProviderConfig?
    @Upsert suspend fun upsert(value: ProviderConfig)
    @Query("DELETE FROM provider_configs WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface PromptProfileDao {
    @Query("SELECT * FROM prompt_profiles WHERE enabled = 1 ORDER BY isDefault DESC, name")
    fun observeEnabled(): Flow<List<PromptProfile>>
    @Query("SELECT * FROM prompt_profiles WHERE id = :id LIMIT 1")
    suspend fun get(id: String): PromptProfile?
    @Upsert suspend fun upsert(value: PromptProfile)
    @Query("DELETE FROM prompt_profiles WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface DictionaryEntryDao {
    @Query("SELECT * FROM dictionary_entries WHERE enabled = 1 ORDER BY phrase")
    fun observeEnabled(): Flow<List<DictionaryEntry>>
    @Upsert suspend fun upsert(value: DictionaryEntry)
    @Query("DELETE FROM dictionary_entries WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface DictationSessionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(value: DictationSession)
}

class DatabaseConverters {
    @TypeConverter fun providerType(value: String): ProviderType = ProviderType.valueOf(value)
    @TypeConverter fun providerType(value: ProviderType): String = value.name
}

@Database(
    entities = [ProviderConfig::class, PromptProfile::class, DictionaryEntry::class, DictationSession::class],
    version = 1,
    exportSchema = true,
)
@TypeConverters(DatabaseConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun providerConfigs(): ProviderConfigDao
    abstract fun promptProfiles(): PromptProfileDao
    abstract fun dictionary(): DictionaryEntryDao
    abstract fun sessions(): DictationSessionDao

    companion object {
        fun create(context: Context): AppDatabase = Room.databaseBuilder(
            context.applicationContext,
            AppDatabase::class.java,
            "voice-keyboard.db",
        ).build()
    }
}
