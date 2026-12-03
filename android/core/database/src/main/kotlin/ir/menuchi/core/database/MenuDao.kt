package ir.menuchi.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MenuDao {

    @Query("SELECT * FROM menus ORDER BY updatedAtEpochMs DESC")
    fun observeMenus(): Flow<List<MenuEntity>>

    @Query("SELECT * FROM menus WHERE id = :id")
    suspend fun getMenuById(id: Long): MenuEntity?

    @Insert
    suspend fun insert(entity: MenuEntity): Long

    @Update
    suspend fun update(entity: MenuEntity)

    @Query("DELETE FROM menus WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT COUNT(*) FROM menus")
    suspend fun count(): Int

    @Query("SELECT slug FROM menus WHERE id != :excludeId")
    suspend fun allSlugsExcept(excludeId: Long): List<String>
}
