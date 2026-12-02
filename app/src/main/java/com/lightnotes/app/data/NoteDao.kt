package com.lightnotes.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
abstract class NoteDao {

    // --- Home-list lightweight queries exclusively against note_metadata ---

    @Query("SELECT * FROM note_metadata WHERE deletedAtUtc IS NULL AND isArchived = 0 ORDER BY isPinned DESC, updatedAt DESC")
    abstract fun observeActiveMetadata(): Flow<List<NoteMetadataEntity>>

    @Query("SELECT * FROM note_metadata WHERE deletedAtUtc IS NULL AND isFavorite = 1 ORDER BY isPinned DESC, updatedAt DESC")
    abstract fun observeFavoriteMetadata(): Flow<List<NoteMetadataEntity>>

    @Query("SELECT * FROM note_metadata WHERE deletedAtUtc IS NULL AND isArchived = 1 ORDER BY updatedAt DESC")
    abstract fun observeArchivedMetadata(): Flow<List<NoteMetadataEntity>>

    @Query("SELECT * FROM note_metadata WHERE deletedAtUtc IS NOT NULL ORDER BY deletedAtUtc DESC")
    abstract fun observeDeletedMetadata(): Flow<List<NoteMetadataEntity>>

    @Query("SELECT * FROM note_metadata WHERE deletedAtUtc IS NULL AND (folderGlobalId = :folderGlobalId OR folderId = :folderId) ORDER BY isPinned DESC, updatedAt DESC")
    abstract fun observeMetadataByFolder(folderGlobalId: String, folderId: Long?): Flow<List<NoteMetadataEntity>>

    @Query("""
        SELECT note_metadata.* FROM note_metadata
        JOIN notes_fts ON note_metadata.noteId = notes_fts.docid
        WHERE notes_fts MATCH :query AND note_metadata.deletedAtUtc IS NULL
        ORDER BY (CASE WHEN LOWER(note_metadata.title) LIKE '%' || LOWER(:rawQuery) || '%' THEN 0 ELSE 1 END), note_metadata.isPinned DESC, note_metadata.updatedAt DESC
    """)
    abstract fun searchMetadataFts(query: String, rawQuery: String): Flow<List<NoteMetadataEntity>>

    @Query("""
        SELECT note_metadata.* FROM note_metadata
        JOIN notes ON note_metadata.noteId = notes.id
        WHERE note_metadata.deletedAtUtc IS NULL AND (notes.title LIKE '%' || :query || '%' OR notes.content LIKE '%' || :query || '%')
        ORDER BY (CASE WHEN LOWER(note_metadata.title) LIKE '%' || LOWER(:query) || '%' THEN 0 ELSE 1 END), note_metadata.isPinned DESC, note_metadata.updatedAt DESC
    """)
    abstract fun searchMetadataLike(query: String): Flow<List<NoteMetadataEntity>>

    @Query("SELECT * FROM note_metadata WHERE noteId = :noteId LIMIT 1")
    abstract suspend fun getMetadataByNoteId(noteId: Long): NoteMetadataEntity?

    // --- Full Note queries (Editor, Search fallback, Backup/Export) ---

    @Query("SELECT * FROM notes WHERE deleted_at_utc IS NULL AND isArchived = 0 ORDER BY isPinned DESC, updatedAt DESC")
    abstract fun getActiveNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE deleted_at_utc IS NOT NULL ORDER BY deleted_at_utc DESC")
    abstract fun getDeletedNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE deleted_at_utc IS NULL AND isPinned = 1 ORDER BY updatedAt DESC")
    abstract fun getPinnedNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE deleted_at_utc IS NULL AND isFavorite = 1 ORDER BY isPinned DESC, updatedAt DESC")
    abstract fun getFavoriteNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE deleted_at_utc IS NULL AND isArchived = 1 ORDER BY updatedAt DESC")
    abstract fun getArchivedNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE deleted_at_utc IS NULL AND (folder_global_id = :folderGlobalId OR folderId = :folderId) ORDER BY isPinned DESC, updatedAt DESC")
    abstract fun getNotesByFolder(folderGlobalId: String, folderId: Long?): Flow<List<NoteEntity>>

    @Query("""
        SELECT notes.* FROM notes
        JOIN notes_fts ON notes.id = notes_fts.docid
        WHERE notes_fts MATCH :query AND notes.deleted_at_utc IS NULL
        ORDER BY notes.isPinned DESC, notes.updatedAt DESC
    """)
    abstract fun searchNotesFts(query: String): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE deleted_at_utc IS NULL AND (title LIKE '%' || :query || '%' OR content LIKE '%' || :query || '%') ORDER BY isPinned DESC, updatedAt DESC")
    abstract fun searchNotesLike(query: String): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    abstract suspend fun getNoteById(id: Long): NoteEntity?

    @Query("SELECT * FROM notes WHERE id IN (:noteIds)")
    abstract suspend fun getNotesByIds(noteIds: List<Long>): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE global_id = :globalId OR uuid = :globalId LIMIT 1")
    abstract suspend fun getNoteByGlobalId(globalId: String): NoteEntity?

    @Query("SELECT * FROM notes")
    abstract suspend fun getAllNotesSync(): List<NoteEntity>

    // --- Raw write primitives ---

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertNoteRaw(note: NoteEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertMetadataRaw(metadata: NoteMetadataEntity)

    @Update
    abstract suspend fun updateNoteRaw(note: NoteEntity)

    @Delete
    abstract suspend fun deleteNoteRaw(note: NoteEntity)

    @Query("DELETE FROM note_metadata WHERE noteId = :noteId")
    abstract suspend fun deleteMetadataByNoteId(noteId: Long)

    @Query("UPDATE notes SET isPinned = :isPinned, updatedAt = :updatedAt WHERE id = :noteId")
    abstract suspend fun updateNotePinRaw(noteId: Long, isPinned: Boolean, updatedAt: Long)

    @Query("UPDATE note_metadata SET isPinned = :isPinned, updatedAt = :updatedAt WHERE noteId = :noteId")
    abstract suspend fun updateMetadataPinRaw(noteId: Long, isPinned: Boolean, updatedAt: Long)

    @Query("UPDATE notes SET isFavorite = :isFavorite, updatedAt = :updatedAt WHERE id = :noteId")
    abstract suspend fun updateNoteFavoriteRaw(noteId: Long, isFavorite: Boolean, updatedAt: Long)

    @Query("UPDATE note_metadata SET isFavorite = :isFavorite, updatedAt = :updatedAt WHERE noteId = :noteId")
    abstract suspend fun updateMetadataFavoriteRaw(noteId: Long, isFavorite: Boolean, updatedAt: Long)

    @Query("UPDATE notes SET folderId = :folderId, folder_global_id = :folderGlobalId, updatedAt = :updatedAt WHERE id = :noteId")
    abstract suspend fun updateNoteFolderRaw(noteId: Long, folderId: Long?, folderGlobalId: String?, updatedAt: Long)

    @Query("UPDATE note_metadata SET folderId = :folderId, folderGlobalId = :folderGlobalId, updatedAt = :updatedAt WHERE noteId = :noteId")
    abstract suspend fun updateMetadataFolderRaw(noteId: Long, folderId: Long?, folderGlobalId: String?, updatedAt: Long)

    @Query("DELETE FROM notes WHERE deleted_at_utc IS NOT NULL")
    abstract suspend fun emptyTrashNotesRaw()

    @Query("DELETE FROM note_metadata WHERE deletedAtUtc IS NOT NULL")
    abstract suspend fun emptyTrashMetadataRaw()

    // --- Atomic @Transaction sync operations keeping notes and note_metadata consistent ---

    @Transaction
    open suspend fun insert(note: NoteEntity): Long {
        val id = insertNoteRaw(note)
        insertMetadataRaw(NoteMetadataEntity.fromNoteEntity(note, id))
        return id
    }

    @Transaction
    open suspend fun update(note: NoteEntity) {
        updateNoteRaw(note)
        insertMetadataRaw(NoteMetadataEntity.fromNoteEntity(note, note.id))
    }

    @Transaction
    open suspend fun delete(note: NoteEntity) {
        deleteMetadataByNoteId(note.id)
        deleteNoteRaw(note)
    }

    @Transaction
    open suspend fun togglePinSync(noteId: Long, isPinned: Boolean, updatedAt: Long) {
        updateNotePinRaw(noteId, isPinned, updatedAt)
        updateMetadataPinRaw(noteId, isPinned, updatedAt)
    }

    @Transaction
    open suspend fun toggleFavoriteSync(noteId: Long, isFavorite: Boolean, updatedAt: Long) {
        updateNoteFavoriteRaw(noteId, isFavorite, updatedAt)
        updateMetadataFavoriteRaw(noteId, isFavorite, updatedAt)
    }

    @Transaction
    open suspend fun updateFolderSync(noteId: Long, folderId: Long?, folderGlobalId: String?, updatedAt: Long) {
        updateNoteFolderRaw(noteId, folderId, folderGlobalId, updatedAt)
        updateMetadataFolderRaw(noteId, folderId, folderGlobalId, updatedAt)
    }

    @Transaction
    open suspend fun emptyTrash() {
        emptyTrashMetadataRaw()
        emptyTrashNotesRaw()
    }

    // FTS maintenance queries
    @Query("INSERT OR REPLACE INTO notes_fts(docid, title, content, tagsCsv) VALUES(:docId, :title, :content, :tagsCsv)")
    abstract suspend fun updateFts(docId: Long, title: String, content: String, tagsCsv: String)

    @Query("DELETE FROM notes_fts WHERE docid = :docId")
    abstract suspend fun deleteFts(docId: Long)
}
