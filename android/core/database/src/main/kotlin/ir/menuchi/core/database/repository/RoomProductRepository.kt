package ir.menuchi.core.database.repository

import ir.menuchi.core.database.MenuchiDatabase
import ir.menuchi.core.database.ProductDao
import ir.menuchi.core.database.mapper.toDomain
import ir.menuchi.core.database.mapper.toEntity
import ir.menuchi.core.domain.model.Product
import ir.menuchi.core.domain.repository.ProductRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomProductRepository(
    private val dao: ProductDao,
    private val db: MenuchiDatabase
) : ProductRepository {

    override fun observeProducts(menuId: Long, query: String): Flow<List<Product>> =
        dao.observeByMenu(menuId, query).map { entities -> entities.map { it.toDomain() } }

    override suspend fun getProduct(id: Long): Product? = dao.getProductById(id)?.toDomain()

    override suspend fun createProduct(product: Product): Long {
        val now = System.currentTimeMillis()
        val entity = product.toEntity().copy(createdAtEpochMs = now, updatedAtEpochMs = now)
        return dao.insert(entity)
    }

    override suspend fun updateProduct(product: Product) {
        val entity = product.toEntity().copy(updatedAtEpochMs = System.currentTimeMillis())
        dao.update(entity)
    }

    override suspend fun deleteProduct(id: Long) {
        dao.deleteById(id)
    }

    override suspend fun setAvailability(id: Long, available: Boolean) {
        dao.setAvailability(id = id, available = available, now = System.currentTimeMillis())
    }

    override suspend fun countProducts(menuId: Long): Int = dao.countByMenu(menuId)
}
