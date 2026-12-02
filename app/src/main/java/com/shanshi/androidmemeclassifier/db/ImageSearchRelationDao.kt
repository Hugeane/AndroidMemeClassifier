package com.shanshi.androidmemeclassifier.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert

@Dao
interface ImageSearchRelationDao {

    @Query("SELECT * FROM image_search_relation WHERE file_path = :filePath LIMIT 1")
    suspend fun findByFilePath(filePath: String): ImageSearchRelation?

    @Insert
    suspend fun insert(item: ImageSearchRelation): Long

    @Update
    suspend fun update(item: ImageSearchRelation)

    @Upsert
    suspend fun upsert(item: ImageSearchRelation)

    @Query(
        "SELECT * FROM image_search_relation WHERE delete_flag = 0 AND " +
            "(keyword LIKE '%' || :keyword || '%' OR ocr_text LIKE '%' || :keyword || '%' OR meme_style LIKE '%' || :keyword || '%') " +
            "ORDER BY update_time DESC"
    )
    suspend fun search(keyword: String): List<ImageSearchRelation>

    @Query("UPDATE image_search_relation SET delete_flag = 1, update_time = :now WHERE file_path IN (:filePaths)")
    suspend fun markDeletedByFilePaths(filePaths: List<String>, now: Long)

    @Query("SELECT file_path FROM image_search_relation WHERE delete_flag = 0")
    suspend fun allRecordedFilePaths(): List<String>

    @Transaction
    suspend fun upsertByFilePath(item: ImageSearchRelation) {
        val existing = findByFilePath(item.filePath)
        val now = System.currentTimeMillis()
        if (existing == null) {
            insert(item.copy(createTime = now, updateTime = now, deleteFlag = 0))
        } else {
            update(
                item.copy(
                    id = existing.id,
                    createTime = existing.createTime,
                    updateTime = now,
                    deleteFlag = 0
                )
            )
        }
    }
}
