package com.example.data.video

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
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "progreso_video")
data class ProgresoVideoEntity(
    @PrimaryKey val idContenido: String,
    val titulo: String,
    val urlPortada: String,
    val indiceEpisodio: Int,
    val numeroEpisodio: Int = indiceEpisodio + 1,
    val posicionMs: Long,
    val duracionMs: Long = 0L,
    val urlFuenteOrigen: String = "",
    val ultimaActualizacion: Long = System.currentTimeMillis(),
) {
    val fraccionProgreso: Float
        get() = if (duracionMs > 0L) (posicionMs.toFloat() / duracionMs.toFloat()).coerceIn(0f, 1f) else 0f
}

@Entity(tableName = "fuentes_video")
data class FuenteVideoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val nombre: String,
    val urlBase: String,
    val rutaBusqueda: String,
    val selectorTarjeta: String,
    val selectorTitulo: String,
    val selectorEnlace: String,
    val selectorImagen: String,
    val categoriasJson: String,
    val activa: Boolean,
    val creadaEn: Long = System.currentTimeMillis(),
)

@Dao
interface ProgresoVideoDao {
    @Query("SELECT * FROM progreso_video ORDER BY ultimaActualizacion DESC LIMIT 20")
    fun observarSeguirViendo(): Flow<List<ProgresoVideoEntity>>

    @Query("SELECT * FROM progreso_video WHERE idContenido = :id LIMIT 1")
    suspend fun obtenerProgreso(id: String): ProgresoVideoEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun guardarProgreso(progreso: ProgresoVideoEntity)

    @Query("DELETE FROM progreso_video WHERE idContenido = :id")
    suspend fun eliminarProgreso(id: String)

    @Query("DELETE FROM progreso_video")
    suspend fun limpiarHistorial()
}

@Dao
interface FuenteVideoDao {
    @Query("SELECT * FROM fuentes_video ORDER BY activa DESC, creadaEn DESC")
    fun observarFuentes(): Flow<List<FuenteVideoEntity>>

    @Query("SELECT * FROM fuentes_video WHERE activa = 1 LIMIT 1")
    suspend fun obtenerFuenteActiva(): FuenteVideoEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun guardarFuente(fuente: FuenteVideoEntity): Long

    @Query("UPDATE fuentes_video SET activa = CASE WHEN id = :id THEN 1 ELSE 0 END")
    suspend fun marcarActiva(id: Long)

    @Query("DELETE FROM fuentes_video WHERE id = :id")
    suspend fun eliminarFuente(id: Long)
}

@Database(
    entities = [ProgresoVideoEntity::class, FuenteVideoEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class VideoDatabase : RoomDatabase() {
    abstract fun progresoVideoDao(): ProgresoVideoDao
    abstract fun fuenteVideoDao(): FuenteVideoDao

    companion object {
        @Volatile
        private var instance: VideoDatabase? = null

        fun getInstance(context: Context): VideoDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    VideoDatabase::class.java,
                    "chatlocal_video.db",
                ).build().also { instance = it }
            }
        }
    }
}
