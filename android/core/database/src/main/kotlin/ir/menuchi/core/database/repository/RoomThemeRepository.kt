package ir.menuchi.core.database.repository

import ir.menuchi.core.database.ThemeDao
import ir.menuchi.core.database.mapper.toDomain
import ir.menuchi.core.database.mapper.toEntity
import ir.menuchi.core.domain.model.ThemeSettings
import ir.menuchi.core.domain.repository.ThemeRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomThemeRepository(
    private val dao: ThemeDao
) : ThemeRepository {

    override fun observeTheme(): Flow<ThemeSettings?> =
        dao.observe().map { entity -> entity?.toDomain() }

    override suspend fun getTheme(): ThemeSettings? = dao.get()?.toDomain()

    override suspend fun saveTheme(theme: ThemeSettings) {
        dao.upsert(theme.toEntity())
    }
}
