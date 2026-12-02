package com.lightnotes.app.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.lightnotes.app.core.model.NoteMetadata

@Entity(
    tableName = "note_metadata",
    foreignKeys = [
        ForeignKey(
            entity = NoteEntity::class,
            parentColumns = ["id"],
            childColumns = ["noteId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["noteId"], unique = true)
    ]
)
data class NoteMetadataEntity(
    @PrimaryKey
    val noteId: Long,
    val globalId: String = "",
    val title: String = "",
    val preview: String = "",
    val updatedAt: Long = 0L,
    val isPinned: Boolean = false,
    val isFavorite: Boolean = false,
    val isArchived: Boolean = false,
    val deletedAtUtc: Long? = null,
    val folderId: Long? = null,
    val folderGlobalId: String? = null,
    val checklistChecked: Int = 0,
    val checklistTotal: Int = 0
) {
    fun toDomain(): NoteMetadata = NoteMetadata(
        noteId = noteId,
        globalId = globalId,
        title = title,
        preview = preview,
        updatedAt = updatedAt,
        isPinned = isPinned,
        isFavorite = isFavorite,
        isArchived = isArchived,
        deletedAtUtc = deletedAtUtc,
        folderId = folderId,
        folderGlobalId = folderGlobalId,
        checklistChecked = checklistChecked,
        checklistTotal = checklistTotal
    )

    companion object {
        private const val PREVIEW_MAX_CHARS = 100

        fun computePreview(content: String): String {
            if (content.isEmpty()) return ""
            val newlineIdx = content.indexOf('\n')
            val end = when {
                newlineIdx in 0..PREVIEW_MAX_CHARS -> newlineIdx
                content.length > PREVIEW_MAX_CHARS -> PREVIEW_MAX_CHARS
                else -> content.length
            }
            return content.substring(0, end)
        }

        fun fromNoteEntity(note: NoteEntity, resolvedNoteId: Long = note.id): NoteMetadataEntity {
            var checked = 0
            var total = 0
            val content = note.content
            var i = 0
            val len = content.length
            while (i + 4 < len) {
                if (content[i] == '-' && content[i + 1] == ' ' && content[i + 2] == '[' && content[i + 4] == ']') {
                    val mark = content[i + 3]
                    if (mark == ' ') {
                        total++
                        i += 5
                        continue
                    } else if (mark == 'x' || mark == 'X') {
                        checked++
                        total++
                        i += 5
                        continue
                    }
                }
                i++
            }
            val effectiveGlobalId = note.globalId.ifBlank { note.uuid }
            val effectiveDeletedAt = note.deletedAtUtc ?: if (note.isDeleted) note.updatedAt else null
            return NoteMetadataEntity(
                noteId = resolvedNoteId,
                globalId = effectiveGlobalId,
                title = note.title,
                preview = computePreview(content),
                updatedAt = note.updatedAt,
                isPinned = note.isPinned,
                isFavorite = note.isFavorite,
                isArchived = note.isArchived,
                deletedAtUtc = effectiveDeletedAt,
                folderId = note.folderId,
                folderGlobalId = note.folderGlobalId,
                checklistChecked = checked,
                checklistTotal = total
            )
        }
    }
}
