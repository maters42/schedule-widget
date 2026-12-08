package com.astra.schedule.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.astra.schedule.R
import com.astra.schedule.data.Lesson
import com.astra.schedule.util.TimeUtils
import com.google.android.material.card.MaterialCardView

class LessonAdapter(
    private val onClick: (Lesson) -> Unit,
    private val onLongClick: (Lesson) -> Unit
) : RecyclerView.Adapter<LessonAdapter.VH>() {

    var items: List<Lesson> = emptyList()
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val card: MaterialCardView = view.findViewById(R.id.lesson_card)
        val start: TextView = view.findViewById(R.id.lesson_start)
        val end: TextView = view.findViewById(R.id.lesson_end)
        val duration: TextView = view.findViewById(R.id.lesson_duration)
        val subject: TextView = view.findViewById(R.id.lesson_subject)
        val meta: TextView = view.findViewById(R.id.lesson_meta)
        val type: TextView = view.findViewById(R.id.lesson_type)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_lesson, parent, false)
        return VH(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val lesson = items[position]
        val context = holder.itemView.context

        holder.start.text = lesson.start
        holder.end.text = lesson.end
        holder.duration.text = TimeUtils.duration(lesson.durationMin)
        holder.subject.text = lesson.subject.ifBlank { "Пара" }

        val meta = buildString {
            if (lesson.room.isNotBlank()) append("ауд. ${lesson.room}")
            if (lesson.teacher.isNotBlank()) {
                if (isNotEmpty()) append(" · ")
                append(lesson.teacher)
            }
        }
        holder.meta.text = meta
        holder.meta.visibility = if (meta.isBlank()) View.GONE else View.VISIBLE

        if (lesson.type.isNotBlank()) {
            holder.type.text = lesson.type
            holder.type.visibility = View.VISIBLE
        } else {
            holder.type.visibility = View.GONE
        }

        val now = TimeUtils.nowMinutes()
        val isToday = lesson.day == TimeUtils.todayIsoDay()
        val isCurrent = isToday && now >= lesson.startMin && now < lesson.endMin
        val isPast = isToday && lesson.endMin <= now

        val stroke = if (isCurrent) R.color.primary else R.color.card_stroke
        holder.card.strokeColor = ContextCompat.getColor(context, stroke)
        holder.card.setCardBackgroundColor(
            ContextCompat.getColor(
                context,
                if (isCurrent) R.color.card_current_bg else R.color.card_bg
            )
        )
        holder.itemView.alpha = if (isPast) 0.55f else 1f

        holder.card.setOnClickListener { onClick(lesson) }
        holder.card.setOnLongClickListener {
            onLongClick(lesson)
            true
        }
    }
}
