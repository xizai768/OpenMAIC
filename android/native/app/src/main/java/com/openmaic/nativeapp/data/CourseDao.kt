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

    @Query(
        "SELECT * FROM classroom_messages WHERE courseId = :courseId AND chapterIndex = :chapterIndex " +
            "ORDER BY createdAt ASC, id ASC",
    )
    fun observeMessages(courseId: String, chapterIndex: Int): Flow<List<ClassroomMessageEntity>>

    @Query(
        "SELECT * FROM classroom_messages WHERE courseId = :courseId AND chapterIndex = :chapterIndex " +
            "ORDER BY createdAt ASC, id ASC",
    )
    suspend fun getMessagesOnce(courseId: String, chapterIndex: Int): List<ClassroomMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ClassroomMessageEntity)

    @Query("UPDATE courses SET currentChapterIndex = :chapterIndex, updatedAt = :updatedAt WHERE id = :courseId")
    suspend fun updateCurrentChapter(courseId: String, chapterIndex: Int, updatedAt: Long)

    @Query("UPDATE courses SET updatedAt = :updatedAt WHERE id = :courseId")
    suspend fun touchCourse(courseId: String, updatedAt: Long)

    @Query("UPDATE courses SET favorite = :favorite WHERE id = :courseId")
    suspend fun updateCourseFavorite(courseId: String, favorite: Boolean)

    @Query("UPDATE classroom_messages SET favorite = :favorite WHERE id = :messageId")
    suspend fun updateMessageFavorite(messageId: String, favorite: Boolean)

    @Query(
        "SELECT m.*, c.title AS courseTitle, ch.title AS chapterTitle " +
            "FROM classroom_messages m " +
            "JOIN courses c ON c.id = m.courseId " +
            "LEFT JOIN chapters ch ON ch.courseId = m.courseId AND ch.orderIndex = m.chapterIndex " +
            "WHERE m.favorite = 1 ORDER BY m.createdAt DESC, m.id DESC",
    )
    fun observeFavoriteMessages(): Flow<List<FavoriteMessageRow>>

    @Query("SELECT * FROM materials WHERE courseId = :courseId ORDER BY createdAt ASC, id ASC")
    suspend fun getMaterialsOnce(courseId: String): List<MaterialEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMaterials(materials: List<MaterialEntity>)

    @Query("DELETE FROM materials WHERE id = :materialId")
    suspend fun deleteMaterial(materialId: String)

    @Query("DELETE FROM classroom_messages WHERE courseId = :courseId")
    suspend fun deleteMessagesForCourse(courseId: String)

    @Query("DELETE FROM exercises WHERE courseId = :courseId")
    suspend fun deleteExercisesForCourse(courseId: String)

    @Query("DELETE FROM materials WHERE courseId = :courseId")
    suspend fun deleteMaterialsForCourse(courseId: String)

    @Query("DELETE FROM chapters WHERE courseId = :courseId")
    suspend fun deleteChaptersForCourse(courseId: String)

    @Query("DELETE FROM courses WHERE id = :courseId")
    suspend fun deleteCourse(courseId: String)

    @Query(
        "SELECT * FROM exercises WHERE courseId = :courseId AND chapterIndex = :chapterIndex " +
            "ORDER BY orderIndex ASC, id ASC",
    )
    fun observeExercises(courseId: String, chapterIndex: Int): Flow<List<ExerciseEntity>>

    @Query(
        "SELECT * FROM exercises WHERE courseId = :courseId AND chapterIndex = :chapterIndex " +
            "ORDER BY orderIndex ASC, id ASC",
    )
    suspend fun getExercisesOnce(courseId: String, chapterIndex: Int): List<ExerciseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExercises(exercises: List<ExerciseEntity>)

    @Query("DELETE FROM exercises WHERE courseId = :courseId AND chapterIndex = :chapterIndex")
    suspend fun deleteExercises(courseId: String, chapterIndex: Int)

    @Query(
        "UPDATE exercises SET userAnswer = :userAnswer, correct = :correct, feedback = :feedback, " +
            "answeredAt = :answeredAt WHERE id = :exerciseId",
    )
    suspend fun updateExerciseAnswer(
        exerciseId: String,
        userAnswer: String,
        correct: Boolean,
        feedback: String?,
        answeredAt: Long,
    )
}
