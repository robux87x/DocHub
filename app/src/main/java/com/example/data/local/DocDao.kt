package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DocDao {
    @Query("SELECT * FROM documents ORDER BY isFavorite DESC, lastOpened DESC")
    fun observeAll(): Flow<List<DocEntity>>

    @Query("SELECT * FROM documents WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): DocEntity?

    @Query("SELECT * FROM documents WHERE uriString = :uriString LIMIT 1")
    suspend fun getByUri(uriString: String): DocEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DocEntity): Long

    @Query("UPDATE documents SET lastOpened = :timestamp WHERE id = :id")
    suspend fun updateLastOpened(id: Long, timestamp: Long)

    @Query("UPDATE documents SET isFavorite = :favorite WHERE id = :id")
    suspend fun updateFavorite(id: Long, favorite: Boolean)

    @Query("UPDATE documents SET name = :newName, uriString = :newUri, lastModified = :modified WHERE id = :id")
    suspend fun rename(id: Long, newName: String, newUri: String, modified: Long)

    @Query("UPDATE documents SET sizeBytes = :sizeBytes, lastModified = :modified WHERE id = :id")
    suspend fun updateFileStats(id: Long, sizeBytes: Long, modified: Long)

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT COUNT(*) FROM documents")
    suspend fun count(): Int
}
