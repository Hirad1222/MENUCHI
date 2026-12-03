package ir.menuchi.core.database.repository

import ir.menuchi.core.common.Slugifier
import ir.menuchi.core.database.MenuDao
import ir.menuchi.core.database.MenuEntity
import ir.menuchi.core.database.MenuchiDatabase
import ir.menuchi.core.database.mapper.toDomain
import ir.menuchi.core.database.mapper.toEntity
import ir.menuchi.core.domain.model.Menu
import ir.menuchi.core.domain.repository.MenuRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomMenuRepository(
    private val dao: MenuDao,
    private val db: MenuchiDatabase
) : MenuRepository {

    override fun observeMenus(): Flow<List<Menu>> =
        dao.observeMenus().map { entities -> entities.map { it.toDomain() } }

    override suspend fun getMenu(id: Long): Menu? = dao.getMenuById(id)?.toDomain()

    override suspend fun createMenu(name: String, description: String): Long {
        val now = System.currentTimeMillis()
        val baseSlug = Slugifier.slugify(name)
        val takenSlugs = dao.allSlugsExcept(CREATE_EXCLUDE_ID).toSet()
        val slug = uniqueSlug(baseSlug, takenSlugs)
        return dao.insert(
            MenuEntity(
                name = name,
                slug = slug,
                description = description,
                isActive = true,
                createdAtEpochMs = now,
                updatedAtEpochMs = now
            )
        )
    }

    override suspend fun updateMenu(menu: Menu) {
        dao.update(menu.toEntity())
    }

    override suspend fun deleteMenu(id: Long) {
        dao.deleteById(id)
    }

    override suspend fun countMenus(): Int = dao.count()

    private fun uniqueSlug(base: String, taken: Set<String>): String {
        if (base !in taken) return base
        var counter = 2
        while (true) {
            val candidate = "$base-$counter"
            if (candidate !in taken) return candidate
            counter++
        }
    }

    companion object {
        // No menu exists yet when creating one, so the sentinel id excludes nothing
        // and allSlugsExcept returns every slug currently stored.
        private const val CREATE_EXCLUDE_ID = -1L
    }
}
