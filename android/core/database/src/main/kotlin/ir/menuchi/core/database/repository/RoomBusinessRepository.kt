package ir.menuchi.core.database.repository

import ir.menuchi.core.database.BusinessDao
import ir.menuchi.core.database.mapper.toDomain
import ir.menuchi.core.database.mapper.toEntity
import ir.menuchi.core.domain.model.Business
import ir.menuchi.core.domain.repository.BusinessRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomBusinessRepository(
    private val dao: BusinessDao
) : BusinessRepository {

    override fun observeBusiness(): Flow<Business?> =
        dao.observe().map { entity -> entity?.toDomain() }

    override suspend fun getBusiness(): Business? = dao.get()?.toDomain()

    override suspend fun saveBusiness(business: Business) {
        dao.upsert(business.toEntity())
    }
}
