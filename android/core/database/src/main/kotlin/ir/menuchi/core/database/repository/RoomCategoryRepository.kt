package ir.menuchi.core.database.repository

import androidx.room.withTransaction
import ir.menuchi.core.database.CategoryDao
import ir.menuchi.core.database.CategoryEntity
import ir.menuchi.core.database.MenuchiDatabase
import ir.menuchi.core.database.mapper.toDomain
import ir.menuchi.core.database.mapper.toEntity
import ir.menuchi.core.domain.model.Category
import ir.menuchi.core.domain.repository.CategoryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomCategoryRepository(
    private val dao: CategoryDao,
    private val db: MenuchiDatabase
) : CategoryRepository {

    override fun observeCategories(menuId: Long): Flow<List<Category>> =
        dao.observeByMenu(menuId).map { entities -> entities.map { it.toDomain() } }

    override suspend fun createCategory(
        menuId: Long,
        name: String,
        description: String,
        displayOrder: Int
    ): Long = dao.insert(
        CategoryEntity(
            menuId = menuId,
            name = name,
            description = description,
            displayOrder = displayOrder
        )
    )

    override suspend fun updateCategory(category: Category) {
        dao.update(category.toEntity())
    }

    override suspend fun deleteCategory(id: Long) {
        dao.deleteById(id)
    }

    override suspend fun reorderCategories(orderedIds: List<Long>) {
        db.withTransaction {
            orderedIds.forEachIndexed { position, id ->
                dao.updateOrder(id = id, position = position)
            }
        }
    }
}
