package ir.menuchi.core.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface BusinessDao {

    @Query("SELECT * FROM business WHERE id = 1 LIMIT 1")
    fun observe(): Flow<BusinessEntity?>

    @Query("SELECT * FROM business WHERE id = 1 LIMIT 1")
    suspend fun get(): BusinessEntity?

    @Upsert
    suspend fun upsert(entity: BusinessEntity)
}
