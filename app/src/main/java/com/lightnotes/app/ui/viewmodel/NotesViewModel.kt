package com.lightnotes.app.ui.viewmodel

import android.app.Application
import androidx.collection.MutableLongSet
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lightnotes.app.core.model.Folder
import com.lightnotes.app.core.model.Note
import com.lightnotes.app.core.model.NoteMetadata
import com.lightnotes.app.core.repository.FolderRepository
import com.lightnotes.app.core.repository.NoteRepository
import com.lightnotes.app.storage.repository.LocalFolderRepository
import com.lightnotes.app.storage.repository.LocalNoteRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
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

    val notesMetadata: Flow<List<NoteMetadata>> = combine(_filter, _searchQuery) { filter, query ->
        Pair(filter, query)
    }.flatMapLatest { (filter, query) ->
        if (query.isNotBlank()) {
            noteRepository.searchMetadata(query)
        } else {
            when (filter.type) {
                NotesFilterType.ALL -> noteRepository.observeActiveMetadata()
                NotesFilterType.FAVORITES -> noteRepository.observeFavoriteMetadata()
                NotesFilterType.ARCHIVE -> noteRepository.observeArchivedMetadata()
                NotesFilterType.TRASH -> noteRepository.observeDeletedMetadata()
                NotesFilterType.FOLDER -> {
                    if (filter.folderGlobalId != null) {
                        noteRepository.observeMetadataByFolder(filter.folderGlobalId)
                    } else {
                        noteRepository.observeActiveMetadata()
                    }
                }
            }
        }
    }

    fun setFilter(filter: NotesFilter) {
        _filter.value = filter
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    suspend fun getNotesByIds(noteIds: MutableLongSet): List<Note> {
        val ids = toLongList(noteIds)
        return noteRepository.getNotesByIds(ids)
    }

    fun togglePin(noteIds: MutableLongSet, onComplete: (pinned: Boolean, count: Int) -> Unit) {
        val ids = toLongList(noteIds)
        viewModelScope.launch {
            val notes = noteRepository.getNotesByIds(ids)
            val allPinned = notes.isNotEmpty() && notes.all { it.isPinned }
            for (note in notes) {
                if (note.isPinned == allPinned) {
                    noteRepository.togglePin(note.globalId)
                }
            }
            onComplete(!allPinned, notes.size)
        }
    }

    fun moveToTrash(noteIds: MutableLongSet) {
        val ids = toLongList(noteIds)
        viewModelScope.launch {
            val notes = noteRepository.getNotesByIds(ids)
            for (note in notes) {
                noteRepository.moveToTrash(note.globalId)
            }
        }
    }

    fun restoreFromTrash(noteIds: MutableLongSet) {
        val ids = toLongList(noteIds)
        viewModelScope.launch {
            val notes = noteRepository.getNotesByIds(ids)
            for (note in notes) {
                noteRepository.restoreFromTrash(note.globalId)
            }
        }
    }

    fun permanentlyDelete(noteIds: MutableLongSet) {
        val ids = toLongList(noteIds)
        viewModelScope.launch {
            val notes = noteRepository.getNotesByIds(ids)
            for (note in notes) {
                noteRepository.permanentlyDelete(note.globalId)
            }
        }
    }

    private fun toLongList(set: MutableLongSet): List<Long> {
        val list = ArrayList<Long>(set.size)
        set.forEach { list.add(it) }
        return list
    }
}
