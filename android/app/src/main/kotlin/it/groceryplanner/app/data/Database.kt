package it.groceryplanner.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/** Profilo, dispensa, piano, lista e prezzi dell'utente, ognuno come documento JSON sincronizzabile. */
@Entity(tableName = "documents")
data class DocumentRow(
    @PrimaryKey val kind: String,
    val payload: String,
    val revision: Int,
    val dirty: Boolean,
    val updatedAt: Long,
    val base: String?,
)

/** Copia locale dei prezzi verificati ricevuti dal server. */
@Entity(tableName = "remote_prices")
data class RemotePriceRow(@PrimaryKey(autoGenerate = true) val id: Long = 0, val payload: String)

@Entity(tableName = "settings")
data class SettingRow(@PrimaryKey val key: String, val value: String)

@Dao
interface DocumentDao {
    @Query("SELECT * FROM documents WHERE kind = :kind")
    fun observe(kind: String): Flow<DocumentRow?>

    @Query("SELECT * FROM documents WHERE kind = :kind")
    suspend fun get(kind: String): DocumentRow?

    @Query("SELECT * FROM documents")
    suspend fun all(): List<DocumentRow>

    @Query("SELECT * FROM documents")
    fun observeAll(): Flow<List<DocumentRow>>

    @Query("SELECT COUNT(*) FROM documents WHERE dirty = 1")
    fun observeDirtyCount(): Flow<Int>

    /** Cambia a ogni modifica non ancora inviata; null se è tutto sincronizzato. */
    @Query("SELECT MAX(updatedAt) FROM documents WHERE dirty = 1")
    fun observeLatestEdit(): Flow<Long?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(row: DocumentRow)

    @Query("DELETE FROM documents")
    suspend fun clear()

    @Query("UPDATE documents SET revision = 0, dirty = 1, base = NULL")
    suspend fun detach()
}

@Dao
interface PriceDao {
    @Query("SELECT * FROM remote_prices ORDER BY id")
    fun observe(): Flow<List<RemotePriceRow>>

    @Insert
    suspend fun insert(rows: List<RemotePriceRow>)

    @Query("DELETE FROM remote_prices")
    suspend fun clear()

    @Transaction
    suspend fun replaceAll(rows: List<RemotePriceRow>) {
        clear()
        insert(rows)
    }
}

@Dao
interface SettingDao {
    @Query("SELECT value FROM settings WHERE `key` = :key")
    fun observe(key: String): Flow<String?>

    @Query("SELECT value FROM settings WHERE `key` = :key")
    suspend fun get(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(row: SettingRow)

    @Query("DELETE FROM settings WHERE `key` = :key")
    suspend fun remove(key: String)
}

@Database(entities = [DocumentRow::class, RemotePriceRow::class, SettingRow::class], version = 1)
abstract class AppDatabase : RoomDatabase() {
    abstract fun documents(): DocumentDao
    abstract fun prices(): PriceDao
    abstract fun settings(): SettingDao

    companion object {
        fun open(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "grocery.db").build()
    }
}
