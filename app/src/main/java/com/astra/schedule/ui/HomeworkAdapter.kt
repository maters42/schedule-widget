package com.astra.schedule.ui

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.astra.schedule.R
import com.astra.schedule.data.Homework
import com.astra.schedule.data.UiStyle
import com.google.android.material.card.MaterialCardView
import com.google.android.material.checkbox.MaterialCheckBox
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Список домашних заданий: галочка «выполнено», предмет, задача и срок. */
class HomeworkAdapter(
    private val onToggle: (Homework, Boolean) -> Unit,
    private val onClick: (Homework) -> Unit,
    private val onLongClick: (Homework) -> Unit
) : RecyclerView.Adapter<HomeworkAdapter.VH>() {

    var items: List<Homework> = emptyList()
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    var style: UiStyle = UiStyle.NOTHING
    var displayTypeface: Typeface = Typeface.DEFAULT_BOLD
    var bodyTypeface: Typeface = Typeface.DEFAULT

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val card: MaterialCardView = view.findViewById(R.id.homework_card)
        val check: MaterialCheckBox = view.findViewById(R.id.homework_check)
        val subject: TextView = view.findViewById(R.id.homework_subject)
        val task: TextView = view.findViewById(R.id.homework_task)
        val due: TextView = view.findViewById(R.id.homework_due)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_homework, parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        val context = holder.itemView.context

        holder.subject.typeface = displayTypeface
        holder.task.typeface = bodyTypeface
        holder.due.typeface = bodyTypeface

        holder.subject.text = item.subject.ifBlank { "Без предмета" }
        holder.task.text = item.task
        holder.task.visibility = if (item.task.isBlank()) View.GONE else View.VISIBLE

        holder.check.setOnCheckedChangeListener(null)
        holder.check.isChecked = item.done
        holder.check.setOnCheckedChangeListener { _, checked -> onToggle(item, checked) }

        // У выполненных — зачёркнутый текст и приглушённый цвет.
        val flags = if (item.done) Paint.STRIKE_THRU_TEXT_FLAG else 0
        holder.subject.paintFlags = (holder.subject.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()) or flags
        holder.itemView.alpha = if (item.done) 0.6f else 1f

        if (item.due > 0L) {
            holder.due.visibility = View.VISIBLE
            holder.due.text = dueLabel(context, item.due)
            val overdue = !item.done && isOverdue(item.due)
            holder.due.setTextColor(
                attrColor(context, if (overdue) R.attr.uiAccent else R.attr.uiTextSecondary)
            )
        } else {
            holder.due.visibility = View.GONE
        }

        holder.card.setOnClickListener { onClick(item) }
        holder.card.setOnLongClickListener {
            onLongClick(item)
            true
        }
    }

    private fun dueLabel(context: Context, millis: Long): String {
        val target = Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val days = Math.round((target.timeInMillis - today.timeInMillis) / 86_400_000.0).toInt()
        return when {
            days == 0 -> "срок сегодня"
            days == 1 -> "срок завтра"
            days < 0 -> "просрочено"
            else -> "до " + SimpleDateFormat("d MMM", Locale("ru")).format(Date(millis))
        }
    }

    private fun isOverdue(millis: Long): Boolean {
        val end = Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
        }
        return end.timeInMillis < System.currentTimeMillis()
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
