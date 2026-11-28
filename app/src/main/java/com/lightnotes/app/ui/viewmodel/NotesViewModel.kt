package com.lightnotes.app.ui.viewmodel

import android.app.Application
import androidx.collection.MutableLongSet
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lightnotes.app.core.model.Folder
import com.lightnotes.app.core.model.Note
import com.lightnotes.app.core.model.NoteIdRegistry
import com.lightnotes.app.core.repository.FolderRepository
import com.lightnotes.app.core.repository.NoteRepository
import com.lightnotes.app.storage.repository.LocalFolderRepository
import com.lightnotes.app.storage.repository.LocalNoteRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class NotesFilterType {
    ALL,
    FAVORITES,
    ARCHIVE,
    TRASH,
    FOLDER
}

data class NotesFilter(
    val type: NotesFilterType = NotesFilterType.ALL,
    val folderGlobalId: String? = null,
    val folderName: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class NotesViewModel @JvmOverloads constructor(
    application: Application,
    private val noteRepository: NoteRepository = LocalNoteRepository.getInstance(application),
    private val folderRepository: FolderRepository = LocalFolderRepository.getInstance(application)
) : AndroidViewModel(application) {

    private val _filter = MutableStateFlow(NotesFilter())
    val filter: StateFlow<NotesFilter> = _filter.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val folders: StateFlow<List<Folder>> = folderRepository.observeAllFolders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val noteHandles: StateFlow<LongArray?> = combine(_filter, _searchQuery) { filter, query ->
        Pair(filter, query)
    }.flatMapLatest { (filter, query) ->
        if (query.isNotBlank()) {
            noteRepository.searchNoteIds(query)
        } else {
            when (filter.type) {
                NotesFilterType.ALL -> noteRepository.observeActiveNoteIds()
                NotesFilterType.FAVORITES -> noteRepository.observeFavoriteNoteIds()
                NotesFilterType.ARCHIVE -> noteRepository.observeArchivedNoteIds()
                NotesFilterType.TRASH -> noteRepository.observeDeletedNoteIds()
                NotesFilterType.FOLDER -> {
                    if (filter.folderGlobalId != null) {
                        noteRepository.observeNoteIdsByFolder(filter.folderGlobalId)
                    } else {
                        noteRepository.observeActiveNoteIds()
                    }
                }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    suspend fun loadInitialPage(limit: Int = 20): List<Note> {
        return noteRepository.getInitialActiveNotes(limit)
    }

    suspend fun fetchNotesByGlobalIds(globalIds: List<String>): List<Note> {
        return noteRepository.getNotesByGlobalIds(globalIds)
    }

    suspend fun resolveAndFetchNotes(handles: MutableLongSet): List<Note> {
        val ids = NoteIdRegistry.resolveAll(handles)
        return noteRepository.getNotesByGlobalIds(ids)
    }

    fun setFilter(filter: NotesFilter) {
        _filter.value = filter
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun togglePin(handles: MutableLongSet, onComplete: (pinned: Boolean, count: Int) -> Unit) {
        val ids = NoteIdRegistry.resolveAll(handles)
        viewModelScope.launch {
            val notes = noteRepository.getNotesByGlobalIds(ids)
            val allPinned = notes.isNotEmpty() && notes.all { it.isPinned }
            for (note in notes) {
                if (note.isPinned == allPinned) {
                    noteRepository.togglePin(note.globalId)
                }
            }
            onComplete(!allPinned, notes.size)
        }
    }

    fun moveToTrash(handles: MutableLongSet) {
        val ids = NoteIdRegistry.resolveAll(handles)
        viewModelScope.launch {
            for (id in ids) {
                noteRepository.moveToTrash(id)
            }
        }
    }

    fun restoreFromTrash(handles: MutableLongSet) {
        val ids = NoteIdRegistry.resolveAll(handles)
        viewModelScope.launch {
            for (id in ids) {
                noteRepository.restoreFromTrash(id)
            }
        }
    }

    fun permanentlyDelete(handles: MutableLongSet) {
        val ids = NoteIdRegistry.resolveAll(handles)
        viewModelScope.launch {
            for (id in ids) {
                noteRepository.permanentlyDelete(id)
            }
        }
    }
}
