package ir.menuchi.core.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ThemeDao {

    @Query("SELECT * FROM theme_settings WHERE id = 1 LIMIT 1")
    fun observe(): Flow<ThemeSettingsEntity?>

    @Query("SELECT * FROM theme_settings WHERE id = 1 LIMIT 1")
    suspend fun get(): ThemeSettingsEntity?

    @Upsert
    suspend fun upsert(entity: ThemeSettingsEntity)
}
