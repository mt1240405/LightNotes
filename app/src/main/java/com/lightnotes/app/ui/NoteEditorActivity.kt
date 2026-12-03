package com.lightnotes.app.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.URLSpan
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListPopupWindow
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.lightnotes.app.R
import com.lightnotes.app.core.model.Note
import com.lightnotes.app.data.PreferencesRepository
import com.lightnotes.app.databinding.ActivityNoteEditorBinding
import com.lightnotes.app.editor.EditHistoryManager
import com.lightnotes.app.markdown.MarkdownEngine
import com.lightnotes.app.markdown.MarkdownSegment
import com.lightnotes.app.markdown.MarkdownTableHelper
import com.lightnotes.app.ui.dialogs.ShareBottomSheet
import com.lightnotes.app.ui.viewmodel.EditorViewModel
import io.noties.markwon.ext.tasklist.TaskListSpan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class NoteEditorActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_NOTE_ID = "extra_note_id"
        const val EXTRA_GLOBAL_ID = "extra_global_id"
        const val EXTRA_FOLDER_ID = "extra_folder_id"
    }

    private lateinit var binding: ActivityNoteEditorBinding
    private val viewModel: EditorViewModel by viewModels()
    private val prefsRepo by lazy { PreferencesRepository.getInstance(this) }

    private var isPreviewMode = false
    private var isPinned = false
    private var isFavorite = false
    private var isArchived = false
    private var selectedFolderGlobalId: String? = null

    private lateinit var editHistoryManager: EditHistoryManager
    private val markdownEngineLazy = lazy { MarkdownEngine.getInstance(this) }
    private val markdownEngine: MarkdownEngine
        get() = markdownEngineLazy.value

    internal fun isMarkdownEngineInitialized(): Boolean = markdownEngineLazy.isInitialized()
    private val dateFormat = SimpleDateFormat("dd/MM/yyyy, h:mm a", Locale.getDefault())

    private var renderedRevision = 0L
    private var isUserTyping = false

    // AI Preferences (Off by default when blank)
    private var aiApiKey: String = ""
    private var aiEndpoint: String = "https://api.openai.com/v1/chat/completions"
    private var aiModel: String = "gpt-4o-mini"

    // Photo picker for lightweight local-only markdown images
    private val pickImageLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            insertImageFromUri(uri)
        }
    }

    // Search inside note
    private val searchMatches = mutableListOf<Int>()
    private var currentSearchIndex = -1

    // Slash command popup
    private data class SlashCommand(
        val title: String,
        val subtitle: String,
        val badge: String,
        val prefix: String,
        val suffix: String = ""
    )
    private var slashPopup: ListPopupWindow? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        HighRefreshRateHelper.applyHighRefreshRate(this)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityNoteEditorBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val localId = intent.getLongExtra(EXTRA_NOTE_ID, 0L).takeIf { it > 0 }
        val globalId = intent.getStringExtra(EXTRA_GLOBAL_ID)

        initViews()
        initKeyboardInsets()
        initEditHistory()
        observePreferences()

        viewModel.initNote(globalId, localId)
        observeViewModel()
    }

    private fun observePreferences() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    prefsRepo.aiApiKeyFlow.collect { key ->
                        aiApiKey = key
                        setupSlashCommandPopup()
                    }
                }
                launch {
                    prefsRepo.aiEndpointFlow.collect { endpoint ->
                        aiEndpoint = endpoint
                    }
                }
                launch {
                    prefsRepo.aiModelFlow.collect { model ->
                        aiModel = model
                    }
                }
            }
        }
    }

    private fun initViews() {
        // Back
        binding.btnBack.setOnClickListener {
            saveAndClose()
        }

        // Preview / Edit Toggle
        binding.btnToggleMode.setOnClickListener {
            togglePreviewMode()
        }

        // Share
        binding.btnShare.setOnClickListener {
            openShareSheet()
        }

        // Overflow menu
        binding.btnOverflowMenu.setOnClickListener {
            showOverflowMenu()
        }

        // Inline Pin
        binding.ivInlinePin.setOnClickListener {
            togglePinState()
        }

        // Formatting toolbar buttons
        binding.btnFormatBold.setOnClickListener { applyFormatting("**", "**") }
        binding.btnFormatItalic.setOnClickListener { applyFormatting("*", "*") }
        binding.btnFormatHeading.setOnClickListener { applyLinePrefix("# ") }
        binding.btnFormatBullet.setOnClickListener { applyLinePrefix("- ") }
        binding.btnFormatNumber.setOnClickListener { applyLinePrefix("1. ") }
        binding.btnFormatChecklist.setOnClickListener { applyLinePrefix("- [ ] ") }
        binding.btnFormatImage.setOnClickListener {
            pickImageLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }
        binding.btnFormatLink.setOnClickListener { applyFormatting("[", "](url)", "text") }
        binding.btnFormatCode.setOnClickListener { applyFormatting("```\n", "\n```") }
        binding.btnFormatQuote.setOnClickListener { applyLinePrefix("> ") }
        binding.btnInsertDivider.setOnClickListener { insertHorizontalDivider() }

        binding.btnUndo.setOnClickListener { editHistoryManager.undo() }
        binding.btnRedo.setOnClickListener { editHistoryManager.redo() }

        // Setup slash command popup
        setupSlashCommandPopup()

        // Content & Title change watchers
        val titleWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (isUserTyping) {
                    val title = binding.etNoteTitle.text.toString()
                    val content = binding.etNoteContent.text.toString()
                    updateMetadataBar(content)
                    viewModel.onContentChanged(title, content)
                }
            }
        }

        val contentWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (isPreviewMode) return
                val text = binding.etNoteContent.text ?: return
                val pos = binding.etNoteContent.selectionStart
                if (pos > 0 && text.length >= pos) {
                    val charBefore = text[pos - 1]
                    if (charBefore == '/') {
                        val isStartOfLine = pos == 1 || text[pos - 2] == '\n'
                        val isAfterSpace = pos > 1 && (text[pos - 2] == ' ' || text[pos - 2] == '\t')
                        if (isStartOfLine || isAfterSpace) {
                            if (slashPopup?.isShowing != true) {
                                slashPopup?.show()
                            }
                            return
                        }
                    }
                }
                if (slashPopup?.isShowing == true) {
                    slashPopup?.dismiss()
                }
            }
            override fun afterTextChanged(s: Editable?) {
                if (isUserTyping) {
                    val title = binding.etNoteTitle.text.toString()
                    val content = binding.etNoteContent.text.toString()
                    updateMetadataBar(content)
                    viewModel.onContentChanged(title, content)
                }
            }
        }

        binding.etNoteTitle.addTextChangedListener(titleWatcher)
        binding.etNoteContent.addTextChangedListener(contentWatcher)

        // Find in note search
        binding.etSearchQuery.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                performSearchInNote(s?.toString().orEmpty())
            }
        })

        binding.btnSearchNext.setOnClickListener { navigateSearchMatch(1) }
        binding.btnSearchPrev.setOnClickListener { navigateSearchMatch(-1) }
        binding.btnCloseSearch.setOnClickListener {
            binding.layoutSearchBar.visibility = View.GONE
            binding.etSearchQuery.setText("")
        }

        // Interactive checkbox touch in preview
        setupPreviewCheckboxToggle()

        // Smooth relative-delta draggable scrollbar thumb for Editor & Preview
        setupScrollThumb()
    }

    private var triggerScrollThumbOnOpen: (() -> Unit)? = null

    private fun setupScrollThumb() {
        val scrollView = binding.scrollView
        val scrollThumb = binding.scrollThumb

        var isDragging = false
        var initialTouchY = 0f
        var initialThumbY = 0f
        var cachedMaxScroll = 1
        var cachedMaxThumbY = 1
        var hasShownOnOpen = false

        val fadeOutRunnable = Runnable {
            if (!isDragging) {
                scrollThumb.animate().alpha(0f).setDuration(250L).start()
            }
        }

        fun computeMaxScroll(): Int {
            val childHeight = scrollView.getChildAt(0)?.height ?: 0
            val availableHeight = (scrollView.height - scrollView.paddingTop - scrollView.paddingBottom).coerceAtLeast(0)
            return (childHeight - availableHeight).coerceAtLeast(0)
        }

        fun computeMaxThumbY(): Int {
            val thumbH = scrollThumb.height.takeIf { it > 0 } ?: (68 * resources.displayMetrics.density).toInt()
            val availableHeight = (scrollView.height - scrollView.paddingTop - scrollView.paddingBottom).coerceAtLeast(0)
            return (availableHeight - thumbH - 16).coerceAtLeast(1)
        }

        fun showThumbAndScheduleFade() {
            if (computeMaxScroll() > 0) {
                scrollThumb.visibility = View.VISIBLE
                scrollThumb.removeCallbacks(fadeOutRunnable)
                scrollThumb.animate().cancel()
                scrollThumb.alpha = 1f
                if (!isDragging) {
                    scrollThumb.postDelayed(fadeOutRunnable, 4000L)
                }
            }
        }

        fun syncThumbPosition(scrollY: Int) {
            val maxScroll = computeMaxScroll()
            if (maxScroll <= 0) {
                scrollThumb.removeCallbacks(fadeOutRunnable)
                scrollThumb.animate().cancel()
                scrollThumb.alpha = 0f
                scrollThumb.visibility = View.INVISIBLE
                return
            }
            scrollThumb.visibility = View.VISIBLE
            val maxThumbY = computeMaxThumbY()
            scrollThumb.translationY = (scrollY.toFloat() / maxScroll.toFloat()).coerceIn(0f, 1f) * maxThumbY
        }

        triggerScrollThumbOnOpen = {
            scrollView.post {
                val maxScroll = computeMaxScroll()
                if (maxScroll > 0) {
                    syncThumbPosition(scrollView.scrollY)
                    showThumbAndScheduleFade()
                }
            }
        }

        val updateThumbVisibility = {
            val maxScroll = computeMaxScroll()
            if (maxScroll > 0) {
                syncThumbPosition(scrollView.scrollY)
                if (!hasShownOnOpen) {
                    hasShownOnOpen = true
                    showThumbAndScheduleFade()
                }
            } else {
                scrollThumb.removeCallbacks(fadeOutRunnable)
                scrollThumb.animate().cancel()
                scrollThumb.alpha = 0f
                scrollThumb.visibility = View.INVISIBLE
            }
        }

        scrollThumb.alpha = 0f
        scrollView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateThumbVisibility() }
        scrollView.getChildAt(0)?.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateThumbVisibility() }

        // 1. Update thumb smoothly whenever ScrollView moves (both from swiping AND dragging)
        scrollView.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            if (!isDragging) {
                val maxScroll = computeMaxScroll()
                if (maxScroll > 0) {
                    syncThumbPosition(scrollY)
                    showThumbAndScheduleFade()
                }
            }
        }

        // 2. Smooth relative-delta dragging on the thumb
        scrollThumb.setOnTouchListener { view, event ->
            val maxScroll = computeMaxScroll()
            if (maxScroll <= 0) return@setOnTouchListener false

            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    isDragging = true
                    view.isPressed = true
                    view.parent.requestDisallowInterceptTouchEvent(true)
                    showThumbAndScheduleFade()

                    cachedMaxScroll = maxScroll.coerceAtLeast(1)
                    cachedMaxThumbY = computeMaxThumbY()

                    initialTouchY = event.rawY
                    initialThumbY = view.translationY
                    true
                }

                android.view.MotionEvent.ACTION_MOVE -> {
                    val deltaY = event.rawY - initialTouchY
                    val newThumbY = (initialThumbY + deltaY).coerceIn(0f, cachedMaxThumbY.toFloat())
                    view.translationY = newThumbY

                    val scrollFraction = newThumbY / cachedMaxThumbY
                    val targetScrollY = Math.round(scrollFraction * cachedMaxScroll)
                    scrollView.scrollTo(0, targetScrollY)
                    true
                }

                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    isDragging = false
                    view.isPressed = false
                    view.parent.requestDisallowInterceptTouchEvent(false)
                    showThumbAndScheduleFade()
                    view.performClick()
                    true
                }

                else -> false
            }
        }
    }

    private fun initEditHistory() {
        editHistoryManager = EditHistoryManager(binding.etNoteContent) { canUndo, canRedo ->
            binding.btnUndo.isEnabled = canUndo
            binding.btnUndo.alpha = if (canUndo) 1.0f else 0.35f
            binding.btnRedo.isEnabled = canRedo
            binding.btnRedo.alpha = if (canRedo) 1.0f else 0.35f
        }
    }

    private fun initKeyboardInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.editorRoot) { _, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())

            // 1. Status bar inset: paddingTop = sysBars.top so toolbar buttons sit cleanly below clock and battery icons
            binding.editorToolbar.setPadding(
                binding.editorToolbar.paddingLeft,
                sysBars.top,
                binding.editorToolbar.paddingRight,
                binding.editorToolbar.paddingBottom
            )

            // 2. Bottom nav/IME inset: paddingBottom = maxOf(sysBars.bottom, ime.bottom) on bottom toolbar
            val bottomInset = maxOf(sysBars.bottom, ime.bottom)
            val extraPadding = if (ime.bottom > 0) (8 * resources.displayMetrics.density).toInt() else 0
            binding.bottomToolbar.setPadding(
                binding.bottomToolbar.paddingLeft,
                binding.bottomToolbar.paddingTop,
                binding.bottomToolbar.paddingRight,
                bottomInset + extraPadding
            )

            // 3. Scroll view bottom padding clears the nav bar in preview mode
            val previewBottomPadding = if (isPreviewMode) sysBars.bottom else 0
            binding.scrollView.setPadding(
                binding.scrollView.paddingLeft,
                binding.scrollView.paddingTop,
                binding.scrollView.paddingRight,
                previewBottomPadding + (24 * resources.displayMetrics.density).toInt()
            )

            insets
        }
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.currentNote.collect { note ->
                    if (note != null && !isUserTyping) {
                        populateNoteUI(note)
                    }
                }
            }
        }
    }

    private fun populateNoteUI(note: Note) {
        isUserTyping = false
        binding.etNoteTitle.setText(note.title)
        binding.etNoteContent.setText(note.content)
        editHistoryManager.initHistory(note.content)

        isPinned = note.isPinned
        isFavorite = note.isFavorite
        isArchived = note.isArchived
        selectedFolderGlobalId = note.folderGlobalId

        updatePinIcon()
        updateMetadataBar(note.content, note.updatedAtUtc)
        isUserTyping = true
        triggerScrollThumbOnOpen?.invoke()
    }

    private fun updateMetadataBar(content: String, timestamp: Long = System.currentTimeMillis()) {
        val dateStr = dateFormat.format(Date(timestamp))
        val words = if (content.isBlank()) 0 else content.trim().split(Regex("\\s+")).size
        val folderName = getFolderName(selectedFolderGlobalId)
        val meta = if (folderName.isNotBlank()) {
            "$dateStr | $words words | $folderName"
        } else {
            "$dateStr | $words words"
        }
        binding.tvEditorDate.text = meta
    }

    private fun getFolderName(folderGlobalId: String?): String {
        if (folderGlobalId.isNullOrBlank()) return ""
        val folders = viewModel.folders.value
        return folders.firstOrNull { it.globalId == folderGlobalId }?.name ?: ""
    }

    private fun updatePinIcon() {
        if (isPinned) {
            binding.ivInlinePin.setImageResource(R.drawable.ic_pin)
            binding.ivInlinePin.setColorFilter(ContextCompat.getColor(this, R.color.brand_amber))
        } else {
            binding.ivInlinePin.setImageResource(R.drawable.ic_pin_outline)
            binding.ivInlinePin.setColorFilter(ContextCompat.getColor(this, R.color.text_hint))
        }
    }

    private fun togglePinState() {
        isPinned = !isPinned
        updatePinIcon()
        viewModel.togglePin(
            binding.etNoteTitle.text.toString(),
            binding.etNoteContent.text.toString()
        )
    }

    private fun togglePreviewMode() {
        isPreviewMode = !isPreviewMode
        if (isPreviewMode) {
            hideKeyboard()
            binding.etNoteContent.visibility = View.GONE
            binding.layoutPreviewContainer.visibility = View.VISIBLE
            binding.bottomToolbar.visibility = View.GONE

            binding.btnToggleMode.text = getString(R.string.edit_label)
            binding.btnToggleMode.setIconResource(R.drawable.ic_edit)

            renderMarkdownPreview()
        } else {
            binding.layoutPreviewContainer.visibility = View.GONE
            binding.etNoteContent.visibility = View.VISIBLE
            binding.bottomToolbar.visibility = View.VISIBLE

            binding.btnToggleMode.text = getString(R.string.preview_label)
            binding.btnToggleMode.setIconResource(R.drawable.ic_eye)

            binding.etNoteContent.requestFocus()
        }
        ViewCompat.requestApplyInsets(binding.editorRoot)
        triggerScrollThumbOnOpen?.invoke()
    }

    private fun renderMarkdownPreview() {
        val content = binding.etNoteContent.text.toString()
        val currentRev = viewModel.documentRevision.value
        val isNight = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val segments = MarkdownTableHelper.parseSegments(content)
        val hasComplexBlocks = segments.any { it is MarkdownSegment.Table || it is MarkdownSegment.Image }

        while (binding.layoutPreviewContainer.childCount > 1) {
            binding.layoutPreviewContainer.removeViewAt(1)
        }

        if (!hasComplexBlocks) {
            binding.tvNoteRendered.visibility = View.VISIBLE
            lifecycleScope.launch {
                val spanned = markdownEngine.parseMarkdownAsync(content)
                if (currentRev >= renderedRevision) {
                    renderedRevision = currentRev
                    binding.tvNoteRendered.text = spanned
                    attachPreviewCheckboxTouchListener(binding.tvNoteRendered, 0)
                }
            }
        } else {
            binding.tvNoteRendered.visibility = View.GONE
            renderedRevision = currentRev
            val density = resources.displayMetrics.density
            val screenWidth = resources.displayMetrics.widthPixels

            segments.forEach { segment ->
                when (segment) {
                    is MarkdownSegment.Prose -> {
                        if (segment.text.isNotBlank() || segments.size == 1) {
                            val tv = TextView(this).apply {
                                layoutParams = LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT
                                )
                                textSize = 16f
                                setLineSpacing(0f, 1.4f)
                                setTextColor(ContextCompat.getColor(this@NoteEditorActivity, R.color.text_primary))
                            }
                            markdownEngine.render(tv, segment.text)
                            attachPreviewCheckboxTouchListener(tv, segment.checkboxOffset)
                            binding.layoutPreviewContainer.addView(tv)
                        }
                    }
                    is MarkdownSegment.Table -> {
                        val tableScrollView = MarkdownTableHelper.createTableScrollView(
                            this,
                            segment.table,
                            markdownEngine.markwon,
                            isNight
                        )
                        binding.layoutPreviewContainer.addView(tableScrollView)
                    }
                    is MarkdownSegment.Image -> {
                        val bitmap = MarkdownTableHelper.decodeSampledBitmap(this, segment.uriString, screenWidth)
                        if (bitmap != null) {
                            val iv = ImageView(this).apply {
                                layoutParams = LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT
                                ).apply {
                                    topMargin = (8 * density).toInt()
                                    bottomMargin = (8 * density).toInt()
                                }
                                adjustViewBounds = true
                                scaleType = ImageView.ScaleType.FIT_CENTER
                                contentDescription = segment.altText
                                setImageBitmap(bitmap)
                            }
                            binding.layoutPreviewContainer.addView(iv)
                        }
                    }
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupPreviewCheckboxToggle() {
        attachPreviewCheckboxTouchListener(binding.tvNoteRendered, 0)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachPreviewCheckboxTouchListener(tv: TextView, checkboxOffset: Int) {
        var downX = 0f
        var downY = 0f

        tv.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    val distance = Math.hypot(dx.toDouble(), dy.toDouble())
                    val touchSlop = ViewConfiguration.get(tv.context).scaledTouchSlop

                    if (distance < touchSlop) {
                        val x = event.x.toInt() - tv.totalPaddingLeft + tv.scrollX
                        val y = event.y.toInt() - tv.totalPaddingTop + tv.scrollY
                        val layout = tv.layout
                        if (layout != null) {
                            val line = layout.getLineForVertical(y)
                            val lineStart = layout.getLineStart(line)
                            val lineEnd = layout.getLineEnd(line)

                            val spanned = tv.text as? Spanned
                            if (spanned != null) {
                                val offset = layout.getOffsetForHorizontal(line, x.toFloat())
                                val urlSpans = spanned.getSpans(offset, offset, URLSpan::class.java)
                                if (urlSpans.isNullOrEmpty()) {
                                    val lineTaskSpans = spanned.getSpans(lineStart, lineEnd, TaskListSpan::class.java)
                                    if (!lineTaskSpans.isNullOrEmpty()) {
                                        val allTaskSpans = spanned.getSpans(0, spanned.length, TaskListSpan::class.java)
                                            .sortedBy { spanned.getSpanStart(it) }
                                        val targetSpan = lineTaskSpans.minByOrNull { spanned.getSpanStart(it) }!!
                                        val localIndex = allTaskSpans.indexOf(targetSpan)

                                        if (localIndex >= 0) {
                                            val currentText = binding.etNoteContent.text.toString()
                                            val targetIndex = checkboxOffset + localIndex
                                            val updated = MarkdownEngine.toggleTaskItem(currentText, targetIndex)
                                            if (updated != currentText) {
                                                val savedScrollY = binding.scrollView.scrollY
                                                binding.etNoteContent.setText(updated)
                                                renderMarkdownPreview()
                                                binding.scrollView.post {
                                                    binding.scrollView.scrollY = savedScrollY
                                                }
                                                val title = binding.etNoteTitle.text.toString()
                                                viewModel.onContentChanged(title, updated)
                                                return@setOnTouchListener true
                                            }
                                        }
                                    }
                                } else {
                                    urlSpans.first().onClick(tv)
                                    return@setOnTouchListener true
                                }
                            }
                        }
                    }
                    v.performClick()
                    false
                }
                MotionEvent.ACTION_CANCEL -> false
                else -> false
            }
        }
    }

    private fun insertHorizontalDivider() {
        editHistoryManager.commitImmediateSnapshot()
        val text = binding.etNoteContent.text ?: return
        val pos = binding.etNoteContent.selectionStart.coerceAtLeast(0).coerceAtMost(text.length)
        val divider = "\n---\n"
        text.insert(pos, divider)
        binding.etNoteContent.setSelection((pos + divider.length).coerceAtMost(text.length))
        editHistoryManager.commitImmediateSnapshot()
    }

    private fun setupSlashCommandPopup() {
        val commands = mutableListOf(
            SlashCommand("H1 Title", "Big section heading", "#", "# "),
            SlashCommand("H2 Subtitle", "Medium subsection heading", "##", "## "),
            SlashCommand("To-do Checkbox", "Interactive task checklist item", "[ ]", "- [ ] "),
            SlashCommand("Bullet List", "Unordered bulleted point", "•", "- "),
            SlashCommand("Numbered List", "Ordered list item", "1.", "1. "),
            SlashCommand("Insert Image", "Pick photo from gallery", "IMG", "![](", ")"),
            SlashCommand("Code Block", "Fenced code block", "</>", "```\n", "\n```"),
            SlashCommand("Quote", "Blockquote / excerpt", "”", "> "),
            SlashCommand("Divider", "Insert horizontal divider line", "---", "\n---\n")
        )
        if (aiApiKey.isNotBlank()) {
            commands.add(SlashCommand("AI Summarize", "Summarize note with AI", "AI", "", ""))
            commands.add(SlashCommand("AI Fix Grammar", "Clean grammar and tone with AI", "AI", "", ""))
            commands.add(SlashCommand("AI Format Markdown", "Format as clean Markdown", "AI", "", ""))
        }

        val popup = ListPopupWindow(this).apply {
            anchorView = binding.bottomToolbar
            isModal = false
            setBackgroundDrawable(ContextCompat.getDrawable(this@NoteEditorActivity, R.drawable.bg_m3_popup_surface))
            width = (240 * resources.displayMetrics.density).toInt()
            height = ListPopupWindow.WRAP_CONTENT

            val adapter = object : BaseAdapter() {
                override fun getCount(): Int = commands.size
                override fun getItem(position: Int): Any = commands[position]
                override fun getItemId(position: Int): Long = position.toLong()
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val view = convertView ?: layoutInflater.inflate(R.layout.item_slash_command, parent, false)
                    val item = commands[position]
                    view.findViewById<TextView>(R.id.tvCommandBadge).text = item.badge
                    view.findViewById<TextView>(R.id.tvCommandTitle).text = item.title
                    view.findViewById<TextView>(R.id.tvCommandSubtitle).text = item.subtitle
                    return view
                }
            }

            setAdapter(adapter)

            setOnItemClickListener { _, _, position, _ ->
                val cmd = commands[position]
                applySlashCommand(cmd)
                dismiss()
            }
        }
        slashPopup = popup
    }

    private fun applySlashCommand(cmd: SlashCommand) {
        val text = binding.etNoteContent.text ?: return
        val pos = binding.etNoteContent.selectionStart
        if (pos > 0 && text.length >= pos && text[pos - 1] == '/') {
            text.delete(pos - 1, pos)
            when (cmd.title) {
                "Insert Image" -> {
                    pickImageLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }
                "AI Summarize" -> executeAiAction(AiAction.SUMMARIZE)
                "AI Fix Grammar" -> executeAiAction(AiAction.FIX_GRAMMAR)
                "AI Format Markdown" -> executeAiAction(AiAction.FORMAT_MARKDOWN)
                else -> {
                    val replacement = "${cmd.prefix}${cmd.suffix}"
                    text.insert(pos - 1, replacement)
                    binding.etNoteContent.setSelection(pos - 1 + cmd.prefix.length)
                }
            }
        }
    }

    private fun insertImageFromUri(uri: Uri) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val imagesDir = File(filesDir, "images").apply { mkdirs() }
                val imageFile = File(imagesDir, "img_${System.currentTimeMillis()}.jpg")
                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(imageFile).use { output ->
                        input.copyTo(output)
                    }
                }
                withContext(Dispatchers.Main) {
                    val markdown = "\n![image](file://${imageFile.absolutePath})\n"
                    val start = binding.etNoteContent.selectionStart.coerceAtLeast(0)
                    binding.etNoteContent.text?.insert(start, markdown)
                    binding.etNoteContent.setSelection((start + markdown.length).coerceAtMost(binding.etNoteContent.length()))
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@NoteEditorActivity, "Failed to import image: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun applyFormatting(prefix: String, suffix: String, defaultPlaceholder: String = "") {
        val start = binding.etNoteContent.selectionStart
        val end = binding.etNoteContent.selectionEnd
        val text = binding.etNoteContent.text ?: return

        if (start >= 0 && end >= 0 && start != end) {
            val min = Math.min(start, end)
            val max = Math.max(start, end)
            val selected = text.subSequence(min, max).toString()
            val replacement = "$prefix$selected$suffix"
            text.replace(min, max, replacement)
            binding.etNoteContent.setSelection(min + prefix.length, min + prefix.length + selected.length)
        } else {
            val pos = if (start >= 0) start else text.length
            val insertText = "$prefix$defaultPlaceholder$suffix"
            text.insert(pos, insertText)
            binding.etNoteContent.setSelection(pos + prefix.length)
        }
    }

    private fun applyLinePrefix(linePrefix: String) {
        val start = binding.etNoteContent.selectionStart
        val text = binding.etNoteContent.text ?: return
        val pos = if (start >= 0) start else 0
        val lineStart = text.lastIndexOf('\n', (pos - 1).coerceAtLeast(0)).let { if (it == -1) 0 else it + 1 }
        text.insert(lineStart, linePrefix)
        binding.etNoteContent.setSelection(pos + linePrefix.length)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.isCtrlPressed) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_B -> {
                    applyFormatting("**", "**")
                    return true
                }
                KeyEvent.KEYCODE_I -> {
                    applyFormatting("*", "*")
                    return true
                }
                KeyEvent.KEYCODE_Z -> {
                    if (event.isShiftPressed) {
                        editHistoryManager.redo()
                    } else {
                        editHistoryManager.undo()
                    }
                    return true
                }
                KeyEvent.KEYCODE_Y -> {
                    editHistoryManager.redo()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun openShareSheet() {
        val title = binding.etNoteTitle.text.toString()
        val content = binding.etNoteContent.text.toString()
        val sheet = ShareBottomSheet.newInstance(title, content)
        sheet.show(supportFragmentManager, "ShareBottomSheet")
    }

    private data class OverflowMenuItem(
        val id: Int,
        val title: CharSequence,
        val isDestructive: Boolean = false
    )

    private fun showOverflowMenu() {
        val density = resources.displayMetrics.density
        val items = mutableListOf(
            OverflowMenuItem(1, "Find in note"),
            OverflowMenuItem(2, if (isPinned) "Unpin note" else "Pin note"),
            OverflowMenuItem(3, if (isFavorite) "Remove from favorites" else "Add to favorites"),
            OverflowMenuItem(4, "Move to folder..."),
            OverflowMenuItem(8, "Add to Home screen")
        )
        if (aiApiKey.isNotBlank()) {
            items.add(OverflowMenuItem(9, "AI Assistant"))
        }
        items.add(OverflowMenuItem(5, if (isArchived) "Unarchive note" else "Archive note"))
        items.add(OverflowMenuItem(6, "Settings"))
        items.add(OverflowMenuItem(7, "Delete note", isDestructive = true))

        val listPopup = ListPopupWindow(this).apply {
            anchorView = binding.btnOverflowMenu
            setDropDownGravity(Gravity.END)
            width = (220 * density).toInt()
            isModal = true
            setBackgroundDrawable(ContextCompat.getDrawable(this@NoteEditorActivity, R.drawable.bg_m3_popup_surface))
        }

        val adapter = object : BaseAdapter() {
            override fun getCount(): Int = items.size
            override fun getItem(position: Int): OverflowMenuItem = items[position]
            override fun getItemId(position: Int): Long = items[position].id.toLong()

            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val item = items[position]
                val textView = (convertView as? TextView) ?: TextView(this@NoteEditorActivity).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        (48 * density).toInt()
                    )
                    gravity = Gravity.CENTER_VERTICAL or Gravity.START
                    val padH = (16 * density).toInt()
                    setPadding(padH, 0, padH, 0)
                    textSize = 14f
                    val typedValue = android.util.TypedValue()
                    theme.resolveAttribute(android.R.attr.selectableItemBackground, typedValue, true)
                    setBackgroundResource(typedValue.resourceId)
                }
                textView.text = item.title
                if (item.isDestructive) {
                    textView.setTextColor(Color.parseColor("#FF453A"))
                } else {
                    textView.setTextColor(ContextCompat.getColor(this@NoteEditorActivity, R.color.text_primary))
                }
                return textView
            }
        }

        listPopup.setAdapter(adapter)
        listPopup.setOnItemClickListener { _, _, position, _ ->
            val item = items[position]
            listPopup.dismiss()
            val title = binding.etNoteTitle.text.toString()
            val content = binding.etNoteContent.text.toString()
            when (item.id) {
                1 -> {
                    binding.layoutSearchBar.visibility = View.VISIBLE
                    binding.etSearchQuery.requestFocus()
                }
                2 -> togglePinState()
                3 -> {
                    isFavorite = !isFavorite
                    viewModel.toggleFavorite(title, content)
                }
                4 -> showMoveToFolderDialog(title, content)
                8 -> pinToHomeScreen()
                9 -> showAiAssistantMenu()
                5 -> {
                    viewModel.archiveNote(title, content) {
                        Toast.makeText(this, "Note archived", Toast.LENGTH_SHORT).show()
                        finish()
                    }
                }
                6 -> {
                    startActivity(Intent(this, SettingsActivity::class.java))
                }
                7 -> {
                    viewModel.moveToTrash(title, content) {
                        Toast.makeText(this, "Note moved to trash", Toast.LENGTH_SHORT).show()
                        finish()
                    }
                }
            }
        }
        listPopup.show()
    }

    private fun pinToHomeScreen() {
        if (ShortcutManagerCompat.isRequestPinShortcutSupported(this)) {
            val currentNote = viewModel.currentNote.value
            val title = binding.etNoteTitle.text.toString().ifBlank { "Untitled Note" }
            val shortcutIntent = Intent(this, NoteEditorActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                putExtra(EXTRA_GLOBAL_ID, currentNote?.globalId)
                putExtra(EXTRA_NOTE_ID, currentNote?.localId ?: 0L)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val icon = IconCompat.createWithResource(this, R.drawable.ic_app_icon)
            val shortcutId = "note_${currentNote?.globalId ?: System.currentTimeMillis()}"
            val pinShortcutInfo = ShortcutInfoCompat.Builder(this, shortcutId)
                .setShortLabel(title.take(25))
                .setLongLabel(title)
                .setIcon(icon)
                .setIntent(shortcutIntent)
                .build()
            val pinned = ShortcutManagerCompat.requestPinShortcut(this, pinShortcutInfo, null)
            if (pinned) {
                Toast.makeText(this, "Shortcut pinned to Home screen", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this, "Home screen shortcuts not supported on this launcher", Toast.LENGTH_SHORT).show()
        }
    }

    private enum class AiAction {
        SUMMARIZE, FIX_GRAMMAR, FORMAT_MARKDOWN
    }

    private fun showAiAssistantMenu() {
        val options = arrayOf("Summarize Note", "Fix Grammar & Tone", "Format as Clean Markdown")
        AlertDialog.Builder(this)
            .setTitle("AI Assistant ($aiModel)")
            .setItems(options) { _, which ->
                val action = when (which) {
                    0 -> AiAction.SUMMARIZE
                    1 -> AiAction.FIX_GRAMMAR
                    else -> AiAction.FORMAT_MARKDOWN
                }
                executeAiAction(action)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun executeAiAction(action: AiAction) {
        val start = binding.etNoteContent.selectionStart
        val end = binding.etNoteContent.selectionEnd
        val text = binding.etNoteContent.text.toString()
        val isSelection = (start in 0 until end)
        val targetText = if (isSelection) text.substring(start, end).trim() else text.trim()

        if (targetText.isBlank()) {
            Toast.makeText(this, "No content for AI to process", Toast.LENGTH_SHORT).show()
            return
        }

        val progressDialog = AlertDialog.Builder(this)
            .setTitle("AI Assistant")
            .setMessage("Processing with $aiModel...")
            .setCancelable(false)
            .create()
        progressDialog.show()

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val systemPrompt = when (action) {
                    AiAction.SUMMARIZE -> "You are a concise executive assistant. Provide a clear, bulleted summary of the following text in markdown. Output only the summary."
                    AiAction.FIX_GRAMMAR -> "Fix any grammar, spelling, punctuation, and tone issues in the following text while preserving its original meaning and markdown formatting. Output only the corrected text."
                    AiAction.FORMAT_MARKDOWN -> "Structure and format the following notes cleanly using standard Markdown headings, lists, and bold text. Output only the formatted markdown."
                }

                val endpointUrl = if (aiEndpoint.isBlank()) "https://api.openai.com/v1/chat/completions" else aiEndpoint
                val url = URL(endpointUrl)
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15000
                    readTimeout = 30000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Authorization", "Bearer $aiApiKey")
                }

                val requestBody = JSONObject().apply {
                    put("model", if (aiModel.isBlank()) "gpt-4o-mini" else aiModel)
                    val messages = JSONArray().apply {
                        put(JSONObject().put("role", "system").put("content", systemPrompt))
                        put(JSONObject().put("role", "user").put("content", targetText))
                    }
                    put("messages", messages)
                    put("temperature", 0.3)
                }

                conn.outputStream.use { os ->
                    os.write(requestBody.toString().toByteArray(Charsets.UTF_8))
                }

                val responseCode = conn.responseCode
                if (responseCode in 200..299) {
                    val responseStr = conn.inputStream.bufferedReader().use { it.readText() }
                    val responseJson = JSONObject(responseStr)
                    val choices = responseJson.optJSONArray("choices")
                    val resultText = choices?.optJSONObject(0)?.optJSONObject("message")?.optString("content") ?: ""

                    withContext(Dispatchers.Main) {
                        progressDialog.dismiss()
                        showAiResultDialog(resultText, isSelection, start, end)
                    }
                } else {
                    val errStr = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: "HTTP $responseCode"
                    withContext(Dispatchers.Main) {
                        progressDialog.dismiss()
                        Toast.makeText(this@NoteEditorActivity, "AI request failed ($responseCode): $errStr", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progressDialog.dismiss()
                    Toast.makeText(this@NoteEditorActivity, "AI error: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun showAiResultDialog(resultText: String, isSelection: Boolean, selStart: Int, selEnd: Int) {
        val dialogBinding = com.lightnotes.app.databinding.DialogAiResultBinding.inflate(layoutInflater)
        dialogBinding.tvAiResultBody.text = resultText
        dialogBinding.btnAiReplace.text = if (isSelection) "Replace Sel." else "Replace"

        val maxScrollHeight = (resources.displayMetrics.heightPixels * 0.50f).toInt()
        val scrollLp = dialogBinding.svAiResult.layoutParams as? androidx.constraintlayout.widget.ConstraintLayout.LayoutParams
        if (scrollLp != null) {
            scrollLp.matchConstraintMaxHeight = maxScrollHeight
            dialogBinding.svAiResult.layoutParams = scrollLp
        }

        val dialog = AlertDialog.Builder(this)
            .setView(dialogBinding.root)
            .create()

        dialogBinding.btnAiClose.setOnClickListener {
            dialog.dismiss()
        }

        dialogBinding.btnAiCopy.setOnClickListener {
            val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("AI Result", resultText))
            Toast.makeText(this, "Copied to clipboard", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }

        dialogBinding.btnAiReplace.setOnClickListener {
            editHistoryManager.commitImmediateSnapshot()
            if (isSelection && selStart in 0..selEnd) {
                binding.etNoteContent.text?.replace(selStart, selEnd, resultText)
            } else {
                binding.etNoteContent.setText(resultText)
            }
            editHistoryManager.commitImmediateSnapshot()
            Toast.makeText(this, "Content updated", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }

        dialogBinding.btnAiAppend.setOnClickListener {
            editHistoryManager.commitImmediateSnapshot()
            val wrappedOutput = "\n---\n$resultText\n---\n"
            val current = binding.etNoteContent.text?.toString().orEmpty()
            val updated = "$current$wrappedOutput"
            binding.etNoteContent.setText(updated)
            binding.etNoteContent.setSelection(updated.length)
            editHistoryManager.commitImmediateSnapshot()
            Toast.makeText(this, "Appended to note", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }

        dialog.show()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.92f).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    private fun showMoveToFolderDialog(title: String, content: String) {
        val folders = viewModel.folders.value
        val folderNames = mutableListOf("No Folder (Root)")
        folderNames.addAll(folders.map { it.name })

        AlertDialog.Builder(this)
            .setTitle("Move to Folder")
            .setItems(folderNames.toTypedArray()) { _, which ->
                val selectedId = if (which == 0) null else folders[which - 1].globalId
                selectedFolderGlobalId = selectedId
                updateMetadataBar(content)
                viewModel.setFolder(selectedId, title, content)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun performSearchInNote(query: String) {
        searchMatches.clear()
        currentSearchIndex = -1
        if (query.isBlank()) {
            binding.tvSearchMatches.text = ""
            return
        }

        val text = binding.etNoteContent.text.toString()
        var index = text.indexOf(query, 0, ignoreCase = true)
        while (index >= 0) {
            searchMatches.add(index)
            index = text.indexOf(query, index + query.length, ignoreCase = true)
        }

        if (searchMatches.isNotEmpty()) {
            navigateSearchMatch(1)
        } else {
            binding.tvSearchMatches.text = "0/0"
        }
    }

    private fun navigateSearchMatch(direction: Int) {
        if (searchMatches.isEmpty()) return
        currentSearchIndex = (currentSearchIndex + direction).let {
            if (it < 0) searchMatches.size - 1
            else if (it >= searchMatches.size) 0
            else it
        }
        val pos = searchMatches[currentSearchIndex]
        binding.tvSearchMatches.text = "${currentSearchIndex + 1}/${searchMatches.size}"
        binding.etNoteContent.setSelection(pos, pos + binding.etSearchQuery.text.length)
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(binding.root.windowToken, 0)
    }

    private fun saveAndClose() {
        val title = binding.etNoteTitle.text.toString()
        val content = binding.etNoteContent.text.toString()
        lifecycleScope.launch {
            viewModel.flushSync(title, content)
            finish()
        }
    }

    override fun onPause() {
        super.onPause()
        val title = binding.etNoteTitle.text.toString()
        val content = binding.etNoteContent.text.toString()
        lifecycleScope.launch {
            viewModel.flushSync(title, content)
        }
    }

    override fun onDestroy() {
        slashPopup?.dismiss()
        slashPopup = null
        binding.tvNoteRendered.setOnTouchListener(null)
        binding.tvNoteRendered.text = null
        while (binding.layoutPreviewContainer.childCount > 1) {
            binding.layoutPreviewContainer.removeViewAt(1)
        }
        searchMatches.clear()
        hideKeyboard()
        super.onDestroy()
    }
}
