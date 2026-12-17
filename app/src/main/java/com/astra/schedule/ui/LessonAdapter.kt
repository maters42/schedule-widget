package com.astra.schedule.ui

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.astra.schedule.R
import com.astra.schedule.data.Lesson
import com.astra.schedule.data.UiStyle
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

    /** Активный стиль: от него зависят радиусы карточек. */
    var style: UiStyle = UiStyle.NOTHING

    /** Шрифт заголовков, времени и предмета. */
    var displayTypeface: Typeface = Typeface.DEFAULT_BOLD

    /** Шрифт вторичного текста (аудитория, тип занятия). */
    var bodyTypeface: Typeface = Typeface.DEFAULT

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val card: MaterialCardView = view.findViewById(R.id.lesson_card)
        val stripe: View = view.findViewById(R.id.lesson_stripe)
        val start: TextView = view.findViewById(R.id.lesson_start)
        val end: TextView = view.findViewById(R.id.lesson_end)
        val duration: TextView = view.findViewById(R.id.lesson_duration)
        val subject: TextView = view.findViewById(R.id.lesson_subject)
        val meta: TextView = view.findViewById(R.id.lesson_meta)
        val note: TextView = view.findViewById(R.id.lesson_note)
        val type: TextView = view.findViewById(R.id.lesson_type)
        val badge: TextView = view.findViewById(R.id.lesson_badge)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_lesson, parent, false)
        return VH(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val lesson = items[position]
        val context = holder.itemView.context
        val cyber = style == UiStyle.CYBERPUNK
        val material = style == UiStyle.MATERIAL

        holder.start.typeface = displayTypeface
        // В Nothing точечный шрифт — только для крупных строк: мелочь читается системным.
        val smallTypeface = if (style == UiStyle.NOTHING) bodyTypeface else displayTypeface
        holder.end.typeface = smallTypeface
        holder.duration.typeface = smallTypeface
        holder.subject.typeface = displayTypeface
        holder.meta.typeface = bodyTypeface
        holder.note.typeface = bodyTypeface
        holder.type.typeface = bodyTypeface
        holder.badge.typeface = bodyTypeface

        holder.start.text = lesson.start
        holder.end.text = lesson.end
        holder.duration.text = TimeUtils.duration(lesson.durationMin)
        val subject = lesson.subject.ifBlank { "Пара" }
        holder.subject.text = if (cyber) subject.uppercase() else subject
        holder.subject.setShadowLayer(
            if (cyber) dp(context, 8f) else 0f,
            0f, 0f,
            if (cyber) 0x5500F0FF else 0
        )
        holder.start.setTextColor(
            attrColor(context, if (cyber || material) R.attr.uiAccent else R.attr.uiText)
        )

        // Цветная метка слева: только если пользователь выбрал цвет.
        val color = LessonPalette.of(lesson.color)
        holder.stripe.setBackgroundColor(
            if (lesson.color == 0) android.graphics.Color.TRANSPARENT else color
        )

        val meta = buildString {
            if (lesson.room.isNotBlank()) {
                append(if (cyber) "[ауд. ${lesson.room}]" else "ауд. ${lesson.room}")
            }
            if (lesson.teacher.isNotBlank()) {
                if (isNotEmpty()) append(" · ")
                append(lesson.teacher)
            }
            if (lesson.group.isNotBlank()) {
                if (isNotEmpty()) append(" · ")
                append(if (cyber) "[${lesson.group}]" else lesson.group)
            }
        }
        holder.meta.text = if (cyber) meta.uppercase() else meta
        holder.meta.visibility = if (meta.isBlank()) View.GONE else View.VISIBLE

        holder.note.text = lesson.note
        holder.note.visibility = if (lesson.note.isBlank()) View.GONE else View.VISIBLE

        if (lesson.type.isNotBlank()) {
            holder.type.text = lesson.type
            holder.type.visibility = View.VISIBLE
        } else {
            holder.type.visibility = View.GONE
        }

        holder.badge.visibility = if (lesson.replaced) View.VISIBLE else View.GONE

        val now = TimeUtils.nowMinutes()
        val isToday = lesson.day == TimeUtils.todayIsoDay()
        val isCurrent = isToday && now >= lesson.startMin && now < lesson.endMin
        val isPast = isToday && lesson.endMin <= now

        holder.card.strokeColor = attrColor(
            context,
            if (isCurrent) R.attr.uiAccent else R.attr.uiStroke
        )
        holder.card.setCardBackgroundColor(
            attrColor(context, if (isCurrent) R.attr.uiCurrent else R.attr.uiCard)
        )
        holder.card.radius = when (style) {
            UiStyle.NOTHING -> dp(context, 18f)
            UiStyle.DETROIT -> dp(context, 2f)
            UiStyle.CYBERPUNK -> 0f
            UiStyle.MATERIAL -> dp(context, 20f)
        }
        holder.itemView.alpha = if (isPast) 0.55f else 1f

        holder.card.setOnClickListener { onClick(lesson) }
        holder.card.setOnLongClickListener {
            onLongClick(lesson)
            true
        }
    }

    private fun dp(context: Context, value: Float): Float =
        value * context.resources.displayMetrics.density

    /** Значение цветового атрибута активной темы. */
    private fun attrColor(context: Context, attr: Int): Int {
        val value = TypedValue()
        if (!context.theme.resolveAttribute(attr, value, true)) return 0
        return if (value.resourceId != 0) {
            ContextCompat.getColor(context, value.resourceId)
        } else {
            value.data
        }
    }
}
