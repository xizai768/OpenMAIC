package com.openmaic.nativeapp.data

import androidx.room.withTransaction
import com.openmaic.nativeapp.course.CoursePlan
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class CourseRepository(private val db: AppDatabase) {
    private val dao = db.courseDao()

    fun observeSummaries(): Flow<List<CourseSummary>> = dao.observeSummaries()

    fun observeCourse(id: String): Flow<CourseWithChapters?> = dao.observeCourse(id)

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
