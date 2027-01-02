package com.openmaic.nativeapp.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import androidx.room.ColumnInfo

@Entity(tableName = "courses")
data class CourseEntity(
    @PrimaryKey val id: String,
    val title: String,
    val topic: String,
    val goal: String,
    val level: String,
    val createdAt: Long,
    val updatedAt: Long,
    @ColumnInfo(defaultValue = "0") val currentChapterIndex: Int = 0,
    @ColumnInfo(defaultValue = "0") val favorite: Boolean = false,
)

@Entity(
    tableName = "chapters",
    foreignKeys = [
        ForeignKey(
            entity = CourseEntity::class,
            parentColumns = ["id"],
            childColumns = ["courseId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("courseId")],
)
data class ChapterEntity(
    @PrimaryKey val id: String,
    val courseId: String,
    val orderIndex: Int,
    val title: String,
    val objectives: List<String>,
)

data class CourseWithChapters(
    @Embedded val course: CourseEntity,
    @Relation(parentColumn = "id", entityColumn = "courseId")
    val chapters: List<ChapterEntity>,
    @Relation(parentColumn = "id", entityColumn = "courseId")
    val materials: List<MaterialEntity>,
)

data class CourseSummary(
    @Embedded val course: CourseEntity,
    val chapterCount: Int,
)

@Entity(
    tableName = "classroom_messages",
    foreignKeys = [
        ForeignKey(
            entity = CourseEntity::class,
            parentColumns = ["id"],
            childColumns = ["courseId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("courseId")],
)
data class ClassroomMessageEntity(
    @PrimaryKey val id: String,
    val courseId: String,
    val chapterIndex: Int,
    val role: String,
    val content: String,
    val createdAt: Long,
    @ColumnInfo(defaultValue = "0") val favorite: Boolean = false,
)

@Entity(
    tableName = "materials",
    foreignKeys = [
        ForeignKey(
            entity = CourseEntity::class,
            parentColumns = ["id"],
            childColumns = ["courseId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("courseId")],
)
data class MaterialEntity(
    @PrimaryKey val id: String,
    val courseId: String,
    val name: String,
    val kind: String,
    val sizeBytes: Long,
    val text: String,
    val charCount: Int,
    val note: String,
    val createdAt: Long,
)

/** Material content ready to be stored together with a newly generated course. */
data class NewMaterial(
    val name: String,
    val kind: String,
    val sizeBytes: Long,
    val text: String,
    val note: String = "",
)

/** A favorited classroom message joined with the labels needed by the favorites tab. */
data class FavoriteMessageRow(
    @Embedded val message: ClassroomMessageEntity,
    val courseTitle: String,
    val chapterTitle: String?,
)

@Entity(
    tableName = "exercises",
    foreignKeys = [
        ForeignKey(
            entity = CourseEntity::class,
            parentColumns = ["id"],
            childColumns = ["courseId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("courseId")],
)
data class ExerciseEntity(
    @PrimaryKey val id: String,
    val courseId: String,
    val chapterIndex: Int,
    val orderIndex: Int,
    val type: String,
    val question: String,
    val options: List<String>,
    val answerIndex: Int,
    val referenceAnswer: String,
    val explanation: String,
    val createdAt: Long,
    val userAnswer: String? = null,
    val correct: Boolean? = null,
    val feedback: String? = null,
    val answeredAt: Long? = null,
)
