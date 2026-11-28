package com.lightnotes.app.ui

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import androidx.collection.MutableLongSet
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.lightnotes.app.R
import com.lightnotes.app.core.cache.AdaptiveNoteCache
import com.lightnotes.app.core.model.Note
import com.lightnotes.app.core.model.NoteIdRegistry
import com.lightnotes.app.databinding.ItemNoteCardBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class NotesAdapter(
    private val noteCache: AdaptiveNoteCache,
    private val onNoteClicked: (Long, View) -> Unit,
    private val onNoteLongClicked: (Long) -> Boolean
) : RecyclerView.Adapter<NotesAdapter.NoteViewHolder>() {

    companion object {
        private val PRESS_INTERPOLATOR = PathInterpolator(0.3f, 0.0f, 0.1f, 1.0f)
        const val PAYLOAD_SELECTION = "selection"
        const val PAYLOAD_DATA = "data"
    }

    var isSelectionMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                if (itemCount > 0) {
                    notifyItemRangeChanged(0, itemCount, PAYLOAD_SELECTION)
                }
            }
        }

    val selectedNoteHandles = MutableLongSet()
    var onSelectionChanged: ((count: Int) -> Unit)? = null

    fun startSelection(handle: Long) {
        if (handle == NoteIdRegistry.INVALID_HANDLE) return
        selectedNoteHandles.clear()
        selectedNoteHandles.add(handle)
        if (!isSelectionMode) {
            isSelectionMode = true
        } else if (itemCount > 0) {
            notifyItemRangeChanged(0, itemCount, PAYLOAD_SELECTION)
        }
        onSelectionChanged?.invoke(selectedNoteHandles.size)
    }

    fun toggleSelection(handle: Long, position: Int) {
        if (handle == NoteIdRegistry.INVALID_HANDLE) return
        if (selectedNoteHandles.contains(handle)) {
            selectedNoteHandles.remove(handle)
        } else {
            selectedNoteHandles.add(handle)
        }
        if (position in 0 until itemCount) {
            notifyItemChanged(position, PAYLOAD_SELECTION)
        }
        onSelectionChanged?.invoke(selectedNoteHandles.size)
    }

    fun selectAll(handles: LongArray) {
        if (selectedNoteHandles.size == handles.size && handles.isNotEmpty()) {
            selectedNoteHandles.clear()
        } else {
            selectedNoteHandles.clear()
            for (h in handles) {
                if (h != NoteIdRegistry.INVALID_HANDLE) selectedNoteHandles.add(h)
            }
        }
        if (itemCount > 0) {
            notifyItemRangeChanged(0, itemCount, PAYLOAD_SELECTION)
        }
        onSelectionChanged?.invoke(selectedNoteHandles.size)
    }

    fun clearSelection() {
        selectedNoteHandles.clear()
        if (isSelectionMode) {
            isSelectionMode = false
        } else if (itemCount > 0) {
            notifyItemRangeChanged(0, itemCount, PAYLOAD_SELECTION)
        }
        onSelectionChanged?.invoke(0)
    }

    override fun getItemCount(): Int = noteCache.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NoteViewHolder {
        val binding = ItemNoteCardBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return NoteViewHolder(binding)
    }

    override fun onViewRecycled(holder: NoteViewHolder) {
        holder.cancelAnimations()
        super.onViewRecycled(holder)
    }

    override fun onBindViewHolder(holder: NoteViewHolder, position: Int) {
        val handle = noteCache.handleAt(position)
        val note = noteCache.getByHandle(handle)
        if (note != null) {
            holder.bind(handle, note)
        } else {
            holder.bindPlaceholder(handle)
            noteCache.onMissingSlot(position)
        }
    }

    override fun onBindViewHolder(holder: NoteViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty() && payloads.all { it == PAYLOAD_SELECTION }) {
            holder.bindSelection(noteCache.handleAt(position))
        } else {
            onBindViewHolder(holder, position)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    inner class NoteViewHolder(private val binding: ItemNoteCardBinding) :
        RecyclerView.ViewHolder(binding.root) {

        private val context = binding.root.context
        private val density = context.resources.displayMetrics.density
        private val pad14 = (14 * density).toInt()
        private val pad38 = (38 * density).toInt()
        private val stroke1 = maxOf(1, (1 * density).toInt())
        private val stroke2 = maxOf(2, (2 * density).toInt())

        private val amberColor = ContextCompat.getColor(context, R.color.brand_amber)
        private val hintColor = ContextCompat.getColor(context, R.color.text_hint)
        private val borderColor = ContextCompat.getColor(context, R.color.card_border)
        private val checklistTextColor = ContextCompat.getColor(context, R.color.badge_checklist_text)
        private val checklistDoneTextColor = ContextCompat.getColor(context, R.color.badge_checklist_done_text)

        private val dateFormat = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
        private val reusableDate = Date()

        init {
            binding.cardNote.setOnTouchListener { v, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        v.animate()
                            .scaleX(0.96f)
                            .scaleY(0.96f)
                            .setDuration(120)
                            .setInterpolator(PRESS_INTERPOLATOR)
                            .start()
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.animate()
                            .scaleX(1.0f)
                            .scaleY(1.0f)
                            .setDuration(120)
                            .setInterpolator(PRESS_INTERPOLATOR)
                            .start()
                    }
                }
                false
            }

            binding.cardNote.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return@setOnClickListener
                val handle = noteCache.handleAt(pos)
                if (handle == NoteIdRegistry.INVALID_HANDLE) return@setOnClickListener
                if (isSelectionMode) {
                    toggleSelection(handle, pos)
                } else {
                    onNoteClicked(handle, binding.cardNote)
                }
            }

            binding.cardNote.setOnLongClickListener {
                val pos = bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return@setOnLongClickListener false
                val handle = noteCache.handleAt(pos)
                if (handle == NoteIdRegistry.INVALID_HANDLE) return@setOnLongClickListener false
                if (isSelectionMode) {
                    toggleSelection(handle, pos)
                    true
                } else {
                    onNoteLongClicked(handle)
                }
            }
        }

        fun bind(handle: Long, note: Note) {
            binding.tvNoteTitle.text = if (note.title.isNotBlank()) note.title else "Untitled Note"

            val preview = note.previewText
            if (preview.isNotBlank()) {
                binding.tvNotePreview.visibility = View.VISIBLE
                binding.tvNotePreview.text = preview
            } else {
                binding.tvNotePreview.visibility = View.GONE
            }

            reusableDate.time = note.updatedAtUtc
            binding.tvNoteDate.text = dateFormat.format(reusableDate)
            binding.ivPinnedBadge.visibility = if (note.isPinned) View.VISIBLE else View.GONE

            // Single-pass checklist count
            val content = note.content
            var unchecked = 0
            var checked = 0
            var i = 0
            val len = content.length
            while (i + 4 < len) {
                if (content[i] == '-' && content[i + 1] == ' ' && content[i + 2] == '[' && content[i + 4] == ']') {
                    val mark = content[i + 3]
                    if (mark == ' ') {
                        unchecked++
                        i += 5
                        continue
                    } else if (mark == 'x' || mark == 'X') {
                        checked++
                        i += 5
                        continue
                    }
                }
                i++
            }

            val totalChecklist = unchecked + checked
            if (totalChecklist > 0) {
                binding.layoutChecklistChip.visibility = View.VISIBLE
                binding.tvChecklistProgress.text = "$checked/$totalChecklist"
                if (checked == totalChecklist) {
                    binding.layoutChecklistChip.setBackgroundResource(R.drawable.bg_checklist_chip_done)
                    binding.tvChecklistProgress.setTextColor(checklistDoneTextColor)
                    binding.ivChecklistIcon.setColorFilter(checklistDoneTextColor)
                } else {
                    binding.layoutChecklistChip.setBackgroundResource(R.drawable.bg_checklist_chip)
                    binding.tvChecklistProgress.setTextColor(checklistTextColor)
                    binding.ivChecklistIcon.setColorFilter(checklistTextColor)
                }
            } else {
                binding.layoutChecklistChip.visibility = View.GONE
            }

            bindSelection(handle)
        }

        fun bindPlaceholder(handle: Long) {
            binding.tvNoteTitle.text = "Loading..."
            binding.tvNotePreview.visibility = View.GONE
            binding.tvNoteDate.text = ""
            binding.ivPinnedBadge.visibility = View.GONE
            binding.layoutChecklistChip.visibility = View.GONE
            bindSelection(handle)
        }

        fun cancelAnimations() {
            binding.cardNote.animate().cancel()
            binding.cardNote.scaleX = 1.0f
            binding.cardNote.scaleY = 1.0f
        }

        fun bindSelection(handle: Long) {
            cancelAnimations()
            val isSelected = selectedNoteHandles.contains(handle)
            if (isSelectionMode) {
                binding.ivSelectionCheck.visibility = View.VISIBLE
                if (binding.layoutCardContent.paddingStart != pad38) {
                    binding.layoutCardContent.setPaddingRelative(pad38, pad14, pad14, pad14)
                }
                if (isSelected) {
                    binding.ivSelectionCheck.setImageResource(R.drawable.ic_check_circle)
                    binding.ivSelectionCheck.setColorFilter(amberColor)
                    binding.cardNote.strokeWidth = stroke2
                    binding.cardNote.strokeColor = amberColor
                } else {
                    binding.ivSelectionCheck.setImageResource(R.drawable.ic_check_circle_outline)
                    binding.ivSelectionCheck.setColorFilter(hintColor)
                    binding.cardNote.strokeWidth = stroke1
                    binding.cardNote.strokeColor = borderColor
                }
            } else {
                binding.ivSelectionCheck.visibility = View.GONE
                if (binding.layoutCardContent.paddingStart != pad14) {
                    binding.layoutCardContent.setPaddingRelative(pad14, pad14, pad14, pad14)
                }
                binding.cardNote.strokeWidth = stroke1
                binding.cardNote.strokeColor = borderColor
            }
        }
    }
}
