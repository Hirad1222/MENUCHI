package ir.menuchi.core.database

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        MenuEntity::class,
        CategoryEntity::class,
        ProductEntity::class,
        BusinessEntity::class,
        ThemeSettingsEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class MenuchiDatabase : RoomDatabase() {

    abstract fun menuDao(): MenuDao

    abstract fun categoryDao(): CategoryDao

    abstract fun productDao(): ProductDao

    abstract fun businessDao(): BusinessDao

    abstract fun themeDao(): ThemeDao

    companion object {
        const val DATABASE_NAME = "menuchi.db"
    }
}
