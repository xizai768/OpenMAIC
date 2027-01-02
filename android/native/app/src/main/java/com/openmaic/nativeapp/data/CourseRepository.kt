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

    suspend fun savePlan(topic: String, goal: String, level: String, plan: CoursePlan): String {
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
        db.withTransaction {
            dao.insertCourse(course)
            dao.insertChapters(chapters)
        }
        return courseId
    }
}
