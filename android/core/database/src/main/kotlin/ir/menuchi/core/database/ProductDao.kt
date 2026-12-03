package ir.menuchi.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProductDao {

    @Query(
        "SELECT * FROM products WHERE menuId = :menuId " +
            "AND (:query = '' OR name LIKE '%' || :query || '%') " +
            "ORDER BY isFeatured DESC, displayOrder ASC, updatedAtEpochMs DESC"
    )
    fun observeByMenu(menuId: Long, query: String): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE id = :id")
    suspend fun getProductById(id: Long): ProductEntity?

    @Insert
    suspend fun insert(entity: ProductEntity): Long

    @Update
    suspend fun update(entity: ProductEntity)

    @Query("DELETE FROM products WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE products SET isAvailable = :available, updatedAtEpochMs = :now WHERE id = :id")
    suspend fun setAvailability(id: Long, available: Boolean, now: Long)

    @Query("SELECT COUNT(*) FROM products WHERE menuId = :menuId")
    suspend fun countByMenu(menuId: Long): Int
}
