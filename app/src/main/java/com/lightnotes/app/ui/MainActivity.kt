package com.lightnotes.app.ui

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.collection.MutableLongSet
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.lightnotes.app.R
import com.lightnotes.app.core.cache.AdaptiveNoteCache
import com.lightnotes.app.core.model.Folder
import com.lightnotes.app.core.model.NoteIdRegistry
import com.lightnotes.app.data.PreferencesRepository
import com.lightnotes.app.databinding.ActivityMainBinding
import com.lightnotes.app.export.BatchExportHelper
import com.lightnotes.app.security.BiometricHelper
import com.lightnotes.app.ui.viewmodel.NotesFilter
import com.lightnotes.app.ui.viewmodel.NotesFilterType
import com.lightnotes.app.ui.viewmodel.NotesViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val viewModel: NotesViewModel by viewModels()
    private val prefsRepo by lazy { PreferencesRepository.getInstance(this) }

    private lateinit var noteCache: AdaptiveNoteCache
    private lateinit var notesAdapter: NotesAdapter
    private lateinit var folderTabAdapter: FolderTabAdapter

    private var isGridView: Boolean = false // Linear list is default per Lite spec
    private var isAppUnlocked: Boolean = false

    // Zero-allocation viewport bounds & 2s settle callback
    private val staggeredFirst = IntArray(2)
    private val staggeredLast = IntArray(2)
    private var visibleFirst = 0
    private var visibleLast = 0
    private val settleHandler = Handler(Looper.getMainLooper())
    private val settleRunnable = Runnable {
        updateVisibleBounds()
        noteCache.onScrollSettled(visibleFirst, visibleLast)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupWindowInsets()
        setupBackPressHandler()
        setupRecyclerViews()
        setupListeners()
        checkAppLock()
        observeData()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        HighRefreshRateHelper.applyHighRefreshRate(this)
    }

    override fun onDestroy() {
        settleHandler.removeCallbacks(settleRunnable)
        super.onDestroy()
    }

    private fun checkAppLock() {
        lifecycleScope.launch {
            val isLockEnabled = withContext(Dispatchers.IO) {
                prefsRepo.biometricLockEnabledFlow.first()
            }
            if (isLockEnabled && !isAppUnlocked && BiometricHelper.canAuthenticate(this@MainActivity)) {
                BiometricHelper.authenticate(
                    activity = this@MainActivity,
                    title = "LightNotes Locked",
                    subtitle = "Verify identity to view notes",
                    onSuccess = { isAppUnlocked = true },
                    onError = { finish() }
                )
            } else {
                isAppUnlocked = true
            }
        }
    }

    private fun setupBackPressHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (notesAdapter.isSelectionMode) {
                    exitSelectionMode()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
            }
        })
    }

    private fun setupWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val systemBars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )

            binding.toolbar.setPadding(
                binding.toolbar.paddingLeft,
                systemBars.top,
                binding.toolbar.paddingRight,
                binding.toolbar.paddingBottom
            )

            binding.selectionToolbar.setPadding(
                binding.selectionToolbar.paddingLeft,
                systemBars.top,
                binding.selectionToolbar.paddingRight,
                binding.selectionToolbar.paddingBottom
            )

            binding.rvNotes.setPadding(
                binding.rvNotes.paddingLeft,
                binding.rvNotes.paddingTop,
                binding.rvNotes.paddingRight,
                systemBars.bottom + 90
            )

            val fabParams = binding.fabAddNote.layoutParams as ViewGroup.MarginLayoutParams
            fabParams.bottomMargin = systemBars.bottom + 24
            binding.fabAddNote.layoutParams = fabParams

            insets
        }
    }

    private fun setupRecyclerViews() {
        folderTabAdapter = FolderTabAdapter { selectedTab ->
            val filter = when (selectedTab.filterType) {
                NotesFilterType.FOLDER -> NotesFilter(
                    type = NotesFilterType.FOLDER,
                    folderGlobalId = selectedTab.folderGlobalId,
                    folderName = selectedTab.name
                )
                else -> NotesFilter(type = selectedTab.filterType)
            }
            viewModel.setFilter(filter)
        }
        binding.rvFolderTabs.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.rvFolderTabs.adapter = folderTabAdapter

        noteCache = AdaptiveNoteCache(
            scope = lifecycleScope,
            fetchNotesByIds = viewModel::fetchNotesByGlobalIds,
            onRangeLoaded = { start, count ->
                if (binding.rvNotes.isComputingLayout) {
                    binding.rvNotes.post { notifyRangeSafe(start, count) }
                } else {
                    notifyRangeSafe(start, count)
                }
            }
        )

        notesAdapter = NotesAdapter(
            noteCache = noteCache,
            onNoteClicked = { handle, _ -> openNoteEditor(handle) },
            onNoteLongClicked = { handle ->
                enterSelectionMode(handle)
                true
            }
        )
        notesAdapter.onSelectionChanged = { count -> updateSelectionUi(count) }

        // Default: Linear list per Lite specification
        updateLayoutManager()
        (binding.rvNotes.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
        binding.rvNotes.adapter = notesAdapter
        binding.rvNotes.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy == 0) return
                updateVisibleBounds()
                noteCache.onScrollDelta(abs(dy), visibleFirst, visibleLast, dy > 0)
            }

            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                settleHandler.removeCallbacks(settleRunnable)
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    settleHandler.postDelayed(settleRunnable, 2000L)
                }
            }
        })
    }

    private fun notifyRangeSafe(start: Int, count: Int) {
        val total = notesAdapter.itemCount
        if (start in 0 until total && count > 0) {
            notesAdapter.notifyItemRangeChanged(start, minOf(count, total - start), NotesAdapter.PAYLOAD_DATA)
        }
    }

    private fun updateVisibleBounds() {
        when (val lm = binding.rvNotes.layoutManager) {
            is LinearLayoutManager -> {
                val first = lm.findFirstVisibleItemPosition()
                val last = lm.findLastVisibleItemPosition()
                if (first != RecyclerView.NO_POSITION) {
                    visibleFirst = first
                    visibleLast = maxOf(first, last)
                }
            }
            is StaggeredGridLayoutManager -> {
                lm.findFirstVisibleItemPositions(staggeredFirst)
                lm.findLastVisibleItemPositions(staggeredLast)
                var minFirst = Int.MAX_VALUE
                var maxLast = 0
                for (pos in staggeredFirst) {
                    if (pos != RecyclerView.NO_POSITION && pos < minFirst) minFirst = pos
                }
                for (pos in staggeredLast) {
                    if (pos != RecyclerView.NO_POSITION && pos > maxLast) maxLast = pos
                }
                if (minFirst != Int.MAX_VALUE) {
                    visibleFirst = minFirst
                    visibleLast = maxOf(minFirst, maxLast)
                }
            }
        }
    }

    private fun updateLayoutManager() {
        if (isGridView) {
            binding.rvNotes.layoutManager =
                StaggeredGridLayoutManager(2, StaggeredGridLayoutManager.VERTICAL).apply {
                    gapStrategy = StaggeredGridLayoutManager.GAP_HANDLING_MOVE_ITEMS_BETWEEN_SPANS
                }
            binding.btnViewToggle.setImageResource(R.drawable.ic_list_view)
        } else {
            binding.rvNotes.layoutManager = LinearLayoutManager(this)
            binding.btnViewToggle.setImageResource(R.drawable.ic_grid_view)
        }
    }

    private fun setupListeners() {
        binding.btnViewToggle.setOnClickListener {
            isGridView = !isGridView
            updateLayoutManager()
        }

        binding.btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        binding.fabAddNote.setOnClickListener {
            val intent = Intent(this, NoteEditorActivity::class.java)
            val currentFilter = viewModel.filter.value
            if (currentFilter.type == NotesFilterType.FOLDER && currentFilter.folderGlobalId != null) {
                intent.putExtra(NoteEditorActivity.EXTRA_FOLDER_ID, currentFilter.folderGlobalId)
            }
            startActivity(intent)
        }

        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val query = s?.toString().orEmpty()
                viewModel.setSearchQuery(query)
                binding.btnClearSearch.visibility = if (query.isNotEmpty()) View.VISIBLE else View.GONE
            }
        })

        binding.btnClearSearch.setOnClickListener { binding.etSearch.setText("") }
        binding.btnSelect.setOnClickListener { enterSelectionMode() }
        binding.btnCloseSelection.setOnClickListener { exitSelectionMode() }
        binding.btnSelectAll.setOnClickListener { handleSelectAll() }
        binding.btnPinSelected.setOnClickListener { handlePinSelected() }
        binding.btnShareSelected.setOnClickListener { handleShareSelected() }
        binding.btnDeleteSelected.setOnClickListener { handleDeleteSelected() }
    }

    private fun observeData() {
        lifecycleScope.launch {
            launch {
                val initialSlice = withContext(Dispatchers.IO) { viewModel.loadInitialPage(20) }
                if (initialSlice.isNotEmpty() && viewModel.noteHandles.value == null) {
                    noteCache.seedInitialPage(initialSlice)
                    notesAdapter.notifyDataSetChanged()
                    binding.layoutEmpty.visibility = View.GONE
                }
            }

            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.noteHandles.collect { handles ->
                        if (handles == null) return@collect
                        updateVisibleBounds()
                        noteCache.updateIndex(handles, visibleFirst, visibleLast)
                        notesAdapter.notifyDataSetChanged()
                        val count = handles.size
                        binding.tvNoteCount.text = "$count ${if (count == 1) "note" else "notes"}"
                        binding.layoutEmpty.visibility = if (count == 0) View.VISIBLE else View.GONE
                    }
                }

                launch {
                    noteCache.isLoading.collect { loading ->
                        binding.progressBurstLoading.visibility = if (loading) View.VISIBLE else View.GONE
                    }
                }

                launch {
                    viewModel.folders.collect { folders ->
                        updateFolderTabs(folders)
                    }
                }
            }
        }
    }

    private fun updateFolderTabs(folders: List<Folder>) {
        val tabs = ArrayList<FolderTabItem>(folders.size + 4)
        tabs.add(FolderTabItem(NotesFilterType.ALL, null, "All Notes"))
        tabs.add(FolderTabItem(NotesFilterType.FAVORITES, null, "Favorites"))
        for (folder in folders) {
            tabs.add(FolderTabItem(NotesFilterType.FOLDER, folder.globalId, folder.name))
        }
        tabs.add(FolderTabItem(NotesFilterType.ARCHIVE, null, "Archive"))
        tabs.add(FolderTabItem(NotesFilterType.TRASH, null, "Trash"))
        folderTabAdapter.submitTabs(tabs)
    }

    private fun openNoteEditor(handle: Long) {
        val globalId = NoteIdRegistry.resolve(handle) ?: return
        val localId = noteCache.getByHandle(handle)?.localId ?: 0L
        val intent = Intent(this, NoteEditorActivity::class.java).apply {
            putExtra(NoteEditorActivity.EXTRA_GLOBAL_ID, globalId)
            putExtra(NoteEditorActivity.EXTRA_NOTE_ID, localId)
        }
        startActivity(intent)
    }

    private fun enterSelectionMode(initialHandle: Long = NoteIdRegistry.INVALID_HANDLE) {
        binding.toolbar.visibility = View.GONE
        binding.selectionToolbar.visibility = View.VISIBLE
        binding.searchContainer.visibility = View.GONE
        binding.fabAddNote.visibility = View.GONE

        val isTrash = viewModel.filter.value.type == NotesFilterType.TRASH
        if (isTrash) {
            binding.btnPinSelected.setImageResource(R.drawable.ic_redo)
            binding.btnPinSelected.contentDescription = "Restore Selected"
        } else {
            binding.btnPinSelected.setImageResource(R.drawable.ic_pin)
            binding.btnPinSelected.contentDescription = "Pin Selected"
        }

        if (initialHandle != NoteIdRegistry.INVALID_HANDLE) {
            notesAdapter.startSelection(initialHandle)
        } else {
            notesAdapter.isSelectionMode = true
            updateSelectionUi(notesAdapter.selectedNoteHandles.size)
        }
    }

    private fun exitSelectionMode() {
        notesAdapter.clearSelection()
        binding.toolbar.visibility = View.VISIBLE
        binding.selectionToolbar.visibility = View.GONE
        binding.searchContainer.visibility = View.VISIBLE
        binding.fabAddNote.visibility = View.VISIBLE
    }

    private fun updateSelectionUi(count: Int) {
        binding.tvSelectedCount.text = "$count selected"
        val hasSelection = count > 0
        binding.btnPinSelected.isEnabled = hasSelection
        binding.btnPinSelected.alpha = if (hasSelection) 1f else 0.4f
        binding.btnShareSelected.isEnabled = hasSelection
        binding.btnShareSelected.alpha = if (hasSelection) 1f else 0.4f
        binding.btnDeleteSelected.isEnabled = hasSelection
        binding.btnDeleteSelected.alpha = if (hasSelection) 1f else 0.4f

        val totalNotes = notesAdapter.itemCount
        if (count == totalNotes && totalNotes > 0) {
            binding.btnSelectAll.setImageResource(R.drawable.ic_check_circle)
            binding.btnSelectAll.setColorFilter(ContextCompat.getColor(this, R.color.brand_amber))
        } else {
            binding.btnSelectAll.setImageResource(R.drawable.ic_check_circle_outline)
            binding.btnSelectAll.setColorFilter(ContextCompat.getColor(this, R.color.text_primary))
        }
    }

    private fun handleSelectAll() {
        notesAdapter.selectAll(noteCache.copyHandles())
    }

    private fun handlePinSelected() {
        val selected = notesAdapter.selectedNoteHandles
        if (selected.isEmpty()) return
        val isTrash = viewModel.filter.value.type == NotesFilterType.TRASH
        if (isTrash) {
            val count = selected.size
            viewModel.restoreFromTrash(selected)
            Toast.makeText(this, "Restored $count notes", Toast.LENGTH_SHORT).show()
            exitSelectionMode()
            return
        }

        viewModel.togglePin(selected) { pinned, count ->
            val msg = if (pinned) "Pinned $count notes" else "Unpinned $count notes"
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }
        exitSelectionMode()
    }

    private fun handleDeleteSelected() {
        val selected = notesAdapter.selectedNoteHandles
        if (selected.isEmpty()) return
        val selectedCount = selected.size
        val isTrash = viewModel.filter.value.type == NotesFilterType.TRASH
        if (isTrash) {
            AlertDialog.Builder(this)
                .setTitle("Delete Permanently?")
                .setMessage("Permanently delete $selectedCount ${if (selectedCount == 1) "note" else "notes"}? This action cannot be undone.")
                .setPositiveButton("Delete") { _, _ ->
                    viewModel.permanentlyDelete(selected)
                    Toast.makeText(this, "Permanently deleted $selectedCount notes", Toast.LENGTH_SHORT).show()
                    exitSelectionMode()
                }
                .setNegativeButton("Cancel", null)
                .show()
        } else {
            AlertDialog.Builder(this)
                .setTitle("Move to Trash?")
                .setMessage("Move $selectedCount ${if (selectedCount == 1) "note" else "notes"} to Trash?")
                .setPositiveButton("Move") { _, _ ->
                    viewModel.moveToTrash(selected)
                    Toast.makeText(this, "Moved $selectedCount notes to Trash", Toast.LENGTH_SHORT).show()
                    exitSelectionMode()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    private fun handleShareSelected() {
        val selected = notesAdapter.selectedNoteHandles
        if (selected.isEmpty()) return

        val snapshot = MutableLongSet(selected.size).apply { addAll(selected) }
        val formats = BatchExportHelper.Format.values()
        val formatNames = formats.map { it.title }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Batch Export as ZIP (${snapshot.size} notes)")
            .setItems(formatNames) { _, which ->
                performBatchExport(snapshot, formats[which])
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun performBatchExport(handlesSnapshot: MutableLongSet, format: BatchExportHelper.Format) {
        lifecycleScope.launch {
            try {
                Toast.makeText(this@MainActivity, "Preparing ZIP export...", Toast.LENGTH_SHORT).show()
                val zipFile = withContext(Dispatchers.IO) {
                    val notes = viewModel.resolveAndFetchNotes(handlesSnapshot)
                    val sharedDir = File(cacheDir, "shared_notes").apply { mkdirs() }
                    val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                    val target = File(sharedDir, "lightnotes_export_$timestamp.zip")
                    BatchExportHelper.exportNotesToZip(this@MainActivity, notes, format, target)
                    target
                }

                val uri = FileProvider.getUriForFile(
                    this@MainActivity,
                    "$packageName.fileprovider",
                    zipFile
                )

                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/zip"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "LightNotes Export")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(sendIntent, "Share ZIP Archive"))
                exitSelectionMode()
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }
}

data class FolderTabItem(
    val filterType: NotesFilterType,
    val folderGlobalId: String? = null,
    val name: String,
    val count: Int = 0
)

class FolderTabAdapter(
    private val onTabSelected: (FolderTabItem) -> Unit
) : RecyclerView.Adapter<FolderTabAdapter.TabViewHolder>() {

    private val tabs = mutableListOf<FolderTabItem>()
    private var selectedPosition = 0

    fun submitTabs(newTabs: List<FolderTabItem>) {
        tabs.clear()
        tabs.addAll(newTabs)
        notifyDataSetChanged()
    }

    fun setSelectedTab(position: Int) {
        val prev = selectedPosition
        selectedPosition = position
        notifyItemChanged(prev)
        notifyItemChanged(selectedPosition)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TabViewHolder {
        val binding = com.lightnotes.app.databinding.ItemFolderTabBinding.inflate(
            android.view.LayoutInflater.from(parent.context), parent, false
        )
        return TabViewHolder(binding)
    }

    override fun onBindViewHolder(holder: TabViewHolder, position: Int) {
        holder.bind(tabs[position], position == selectedPosition)
    }

    override fun getItemCount(): Int = tabs.size

    inner class TabViewHolder(private val binding: com.lightnotes.app.databinding.ItemFolderTabBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(item: FolderTabItem, isSelected: Boolean) {
            val context = binding.root.context
            binding.tvTabName.text = if (item.count > 0) "${item.name} (${item.count})" else item.name

            if (isSelected) {
                binding.tvTabName.setBackgroundResource(R.drawable.bg_folder_tab_selected)
                binding.tvTabName.setTextColor(ContextCompat.getColor(context, R.color.brand_amber))
            } else {
                binding.tvTabName.setBackgroundResource(R.drawable.bg_folder_tab_unselected)
                binding.tvTabName.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            }

            binding.root.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION && pos != selectedPosition) {
                    setSelectedTab(pos)
                    onTabSelected(item)
                }
            }
        }
    }
}
