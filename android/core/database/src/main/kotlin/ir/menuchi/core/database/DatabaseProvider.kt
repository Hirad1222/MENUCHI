package ir.menuchi.core.database

import android.content.Context
import androidx.room.Room

object DatabaseProvider {

    fun create(context: Context): MenuchiDatabase =
        Room.databaseBuilder(
            context.applicationContext,
            MenuchiDatabase::class.java,
            MenuchiDatabase.DATABASE_NAME
        ).build()
}
