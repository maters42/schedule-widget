package com.astra.schedule.ui

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.astra.schedule.R
import com.astra.schedule.data.Habit
import com.astra.schedule.data.ScheduleRepository
import com.astra.schedule.data.UiStyle
import com.google.android.material.card.MaterialCardView
import com.google.android.material.checkbox.MaterialCheckBox

/**
 * Список привычек: галочка на сегодня, серия дней и точки за последнюю неделю.
 * История считается в репозитории, адаптер только рисует.
 */
class HabitAdapter(
    private val onToggle: (Habit, Boolean) -> Unit,
    private val onClick: (Habit) -> Unit,
    private val onLongClick: (Habit) -> Unit
) : RecyclerView.Adapter<HabitAdapter.VH>() {

    var items: List<Habit> = emptyList()
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    var style: UiStyle = UiStyle.NOTHING
    var displayTypeface: Typeface = Typeface.DEFAULT_BOLD
    var bodyTypeface: Typeface = Typeface.DEFAULT

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val card: MaterialCardView = view.findViewById(R.id.habit_card)
        val check: MaterialCheckBox = view.findViewById(R.id.habit_check)
        val name: TextView = view.findViewById(R.id.habit_name)
        val streak: TextView = view.findViewById(R.id.habit_streak)
        val time: TextView = view.findViewById(R.id.habit_time)
        val dots: LinearLayout = view.findViewById(R.id.habit_dots)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_habit, parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val habit = items[position]
        val context = holder.itemView.context
        holder.name.typeface = displayTypeface
        holder.streak.typeface = bodyTypeface
        holder.time.typeface = bodyTypeface

        holder.name.text = habit.name.ifBlank { "Привычка" }
        val done = ScheduleRepository.isHabitDone(context, habit.id)
        holder.check.setOnCheckedChangeListener(null)
        holder.check.isChecked = done
        holder.check.setOnCheckedChangeListener { _, checked -> onToggle(habit, checked) }

        val streak = ScheduleRepository.habitStreak(context, habit.id)
        holder.streak.text = when {
            streak <= 0 -> ""
            streak == 1 -> "1 день"
            streak < 5 -> "$streak дня"
            else -> "$streak дней"
        }
        holder.streak.setTextColor(attrColor(context, R.attr.uiAccent))

        if (habit.time.isNotBlank()) {
            holder.time.visibility = View.VISIBLE
            holder.time.text = "напоминание в ${habit.time}"
        } else {
            holder.time.visibility = View.GONE
        }

        buildDots(context, holder.dots, habit)
        holder.card.setOnClickListener { onClick(habit) }
        holder.card.setOnLongClickListener {
            onLongClick(habit)
            true
        }
    }

    /** Семь точек: слева — неделю назад, справа — сегодня. */
    private fun buildDots(context: Context, container: LinearLayout, habit: Habit) {
        container.removeAllViews()
        val history = ScheduleRepository.habitHistory(context, habit.id, 7)
        val accent = LessonPalette.of(habit.color).let {
            if (it == 0) attrColor(context, R.attr.uiAccent) else it
        }
        val empty = attrColor(context, R.attr.uiTextTertiary)
        val dp = context.resources.displayMetrics.density
        history.forEachIndexed { index, isDone ->
            val dot = TextView(context).apply {
                text = "●"
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(if (isDone) accent else empty)
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                ).apply { marginEnd = (3 * dp).toInt() }
                alpha = if (index == history.lastIndex) 1f else 0.85f
            }
            container.addView(dot)
        }
    }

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
