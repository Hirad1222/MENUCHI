package ir.menuchi.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {

    @Query("SELECT * FROM categories WHERE menuId = :menuId ORDER BY displayOrder ASC")
    fun observeByMenu(menuId: Long): Flow<List<CategoryEntity>>

    @Insert
    suspend fun insert(entity: CategoryEntity): Long

    @Update
    suspend fun update(entity: CategoryEntity)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM categories WHERE menuId = :menuId ORDER BY displayOrder ASC")
    suspend fun categoriesForMenu(menuId: Long): List<CategoryEntity>

    @Query("UPDATE categories SET displayOrder = :position WHERE id = :id")
    suspend fun updateOrder(id: Long, position: Int)
}
