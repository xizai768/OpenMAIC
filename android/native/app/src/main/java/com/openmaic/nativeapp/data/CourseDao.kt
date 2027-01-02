package com.openmaic.nativeapp.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface CourseDao {
    @Query(
        "SELECT c.*, (SELECT COUNT(*) FROM chapters WHERE chapters.courseId = c.id) AS chapterCount " +
            "FROM courses c ORDER BY c.updatedAt DESC",
    )
    fun observeSummaries(): Flow<List<CourseSummary>>

    @Transaction
    @Query("SELECT * FROM courses WHERE id = :id")
    fun observeCourse(id: String): Flow<CourseWithChapters?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCourse(course: CourseEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChapters(chapters: List<ChapterEntity>)
}
