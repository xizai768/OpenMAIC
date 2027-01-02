package com.openmaic.nativeapp.data

import androidx.room.withTransaction
import com.openmaic.nativeapp.course.CoursePlan
import com.openmaic.nativeapp.course.ExerciseItem
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class CourseRepository(private val db: AppDatabase) {
    private val dao = db.courseDao()

    fun observeSummaries(): Flow<List<CourseSummary>> = dao.observeSummaries()

    fun observeCourse(id: String): Flow<CourseWithChapters?> = dao.observeCourse(id)

    fun observeMessages(courseId: String, chapterIndex: Int): Flow<List<ClassroomMessageEntity>> =
        dao.observeMessages(courseId, chapterIndex)

    fun observeFavoriteMessages(): Flow<List<FavoriteMessageRow>> = dao.observeFavoriteMessages()

    suspend fun getMessages(courseId: String, chapterIndex: Int): List<ClassroomMessageEntity> =
        dao.getMessagesOnce(courseId, chapterIndex)

    suspend fun appendMessage(courseId: String, chapterIndex: Int, role: String, content: String) {
        val now = System.currentTimeMillis()
        db.withTransaction {
            dao.insertMessage(
                ClassroomMessageEntity(
                    id = UUID.randomUUID().toString(),
                    courseId = courseId,
                    chapterIndex = chapterIndex,
                    role = role,
                    content = content,
                    createdAt = now,
                ),
            )
            dao.touchCourse(courseId, now)
        }
    }

    suspend fun setCurrentChapter(courseId: String, chapterIndex: Int) {
        val now = System.currentTimeMillis()
        db.withTransaction { dao.updateCurrentChapter(courseId, chapterIndex, now) }
    }

    suspend fun setCourseFavorite(courseId: String, favorite: Boolean) {
        dao.updateCourseFavorite(courseId, favorite)
    }

    suspend fun setMessageFavorite(messageId: String, favorite: Boolean) {
        dao.updateMessageFavorite(messageId, favorite)
    }

    suspend fun getMaterials(courseId: String): List<MaterialEntity> = dao.getMaterialsOnce(courseId)

    suspend fun addMaterials(courseId: String, materials: List<NewMaterial>) {
        if (materials.isEmpty()) return
        val now = System.currentTimeMillis()
        val entities = materials.mapIndexed { index, material ->
            MaterialEntity(
                id = UUID.randomUUID().toString(),
                courseId = courseId,
                name = material.name,
                kind = material.kind,
                sizeBytes = material.sizeBytes,
                text = material.text,
                charCount = material.text.length,
                note = material.note,
                createdAt = now + index,
            )
        }
        db.withTransaction {
            dao.insertMaterials(entities)
            dao.touchCourse(courseId, now)
        }
    }

    suspend fun deleteMaterial(materialId: String) {
        dao.deleteMaterial(materialId)
    }

    suspend fun deleteCourse(courseId: String) {
        db.withTransaction {
            dao.deleteMessagesForCourse(courseId)
            dao.deleteExercisesForCourse(courseId)
            dao.deleteMaterialsForCourse(courseId)
            dao.deleteChaptersForCourse(courseId)
            dao.deleteCourse(courseId)
        }
    }

    fun observeExercises(courseId: String, chapterIndex: Int): Flow<List<ExerciseEntity>> =
        dao.observeExercises(courseId, chapterIndex)

    suspend fun getExercises(courseId: String, chapterIndex: Int): List<ExerciseEntity> =
        dao.getExercisesOnce(courseId, chapterIndex)

    suspend fun replaceExercises(courseId: String, chapterIndex: Int, items: List<ExerciseItem>) {
        val now = System.currentTimeMillis()
        val entities = items.mapIndexed { index, item ->
            ExerciseEntity(
                id = UUID.randomUUID().toString(),
                courseId = courseId,
                chapterIndex = chapterIndex,
                orderIndex = index,
                type = item.type,
                question = item.question,
                options = item.options,
                answerIndex = item.answerIndex,
                referenceAnswer = item.referenceAnswer,
                explanation = item.explanation,
                createdAt = now,
            )
        }
        db.withTransaction {
            dao.deleteExercises(courseId, chapterIndex)
            dao.insertExercises(entities)
            dao.touchCourse(courseId, now)
        }
    }

    suspend fun saveAnswer(exerciseId: String, userAnswer: String, correct: Boolean, feedback: String?) {
        dao.updateExerciseAnswer(
            exerciseId = exerciseId,
            userAnswer = userAnswer,
            correct = correct,
            feedback = feedback,
            answeredAt = System.currentTimeMillis(),
        )
    }

    suspend fun savePlan(
        topic: String,
        goal: String,
        level: String,
        plan: CoursePlan,
        materials: List<NewMaterial> = emptyList(),
    ): String {
        val now = System.currentTimeMillis()
        val courseId = UUID.randomUUID().toString()
        val course = CourseEntity(
            id = courseId,
            title = plan.title,
            topic = topic.trim(),
            goal = goal.trim(),
            level = level.trim().ifEmpty { "基础" },
            createdAt = now,
            updatedAt = now,
        )
        val chapters = plan.chapters.mapIndexed { index, chapter ->
            ChapterEntity(
                id = UUID.randomUUID().toString(),
                courseId = courseId,
                orderIndex = index,
                title = chapter.title,
                objectives = chapter.objectives,
            )
        }
        val materialEntities = materials.mapIndexed { index, material ->
            MaterialEntity(
                id = UUID.randomUUID().toString(),
                courseId = courseId,
                name = material.name,
                kind = material.kind,
                sizeBytes = material.sizeBytes,
                text = material.text,
                charCount = material.text.length,
                note = material.note,
                createdAt = now + index,
            )
        }
        db.withTransaction {
            dao.insertCourse(course)
            dao.insertChapters(chapters)
            if (materialEntities.isNotEmpty()) {
                dao.insertMaterials(materialEntities)
            }
        }
        return courseId
    }
}
