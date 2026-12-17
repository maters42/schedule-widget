package com.astra.schedule.widget

import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.annotation.LayoutRes
import com.astra.schedule.R
import com.astra.schedule.data.UiStyle

/**
 * Набор ресурсов виджета для выбранного стиля.
 *
 * RemoteViews раздувается в контексте лончера, поэтому тема приложения и `?attr`
 * там недоступны: у каждого стиля свои layout'ы, цвета и drawable.
 */
internal class WidgetStyle(
    @LayoutRes val layout: Int,
    @LayoutRes val rowLayout: Int,
    @ColorRes val text: Int,
    @ColorRes val textSecondary: Int,
    @ColorRes val textPast: Int,
    @ColorRes val accent: Int,
    @DrawableRes val bar: Int,
    @DrawableRes val barPast: Int,
    @DrawableRes val rowPlain: Int,
    @DrawableRes val rowCurrent: Int,
    /** Префикс заголовка: у Cyberpunk это «// », у остальных пусто. */
    val titlePrefix: String,
    /** Капс для строк списка и бейджа (терминальный стиль). */
    val uppercase: Boolean = false,
    /** Аудитория в квадратных скобках: «[АУД. 305]». */
    val bracketRoom: Boolean = false,
    /** Два «глитч»-TextClock со сдвигом под основными часами. */
    val ghostClock: Boolean = false,
    /** Номер строки в списке (терминальная нумерация «01», «02»…). */
    val numberedRows: Boolean = false,
    /** Заголовок шапки капсом (в Material You — обычный регистр). */
    val titleUppercase: Boolean = true
) {
    companion object {
        fun of(style: UiStyle): WidgetStyle = when (style) {
            UiStyle.NOTHING -> WidgetStyle(
                layout = R.layout.widget_schedule,
                rowLayout = R.layout.widget_row,
                text = R.color.widget_text,
                textSecondary = R.color.widget_text_secondary,
                textPast = R.color.widget_text_past,
                accent = R.color.widget_accent,
                bar = R.drawable.widget_bar,
                barPast = R.drawable.widget_bar_past,
                rowPlain = R.drawable.widget_row_plain,
                rowCurrent = R.drawable.widget_row_current,
                titlePrefix = ""
            )
            UiStyle.DETROIT -> WidgetStyle(
                layout = R.layout.widget_schedule_detroit,
                rowLayout = R.layout.widget_row_detroit,
                text = R.color.detroit_text,
                textSecondary = R.color.detroit_text_secondary,
                textPast = R.color.detroit_text_past,
                accent = R.color.detroit_accent,
                bar = R.drawable.widget_bar_detroit,
                barPast = R.drawable.widget_bar_past_detroit,
                rowPlain = R.drawable.widget_row_plain_detroit,
                rowCurrent = R.drawable.widget_row_current_detroit,
                titlePrefix = "",
                uppercase = true
            )
            UiStyle.CYBERPUNK -> WidgetStyle(
                layout = R.layout.widget_schedule_cyber,
                rowLayout = R.layout.widget_row_cyber,
                text = R.color.cyber_text,
                textSecondary = R.color.cyber_text_secondary,
                textPast = R.color.cyber_text_past,
                accent = R.color.cyber_accent,
                bar = R.drawable.widget_bar_cyber,
                barPast = R.drawable.widget_bar_past_cyber,
                rowPlain = R.drawable.widget_row_plain_cyber,
                rowCurrent = R.drawable.widget_row_current_cyber,
                titlePrefix = "// ",
                uppercase = true,
                bracketRoom = true,
                ghostClock = true,
                numberedRows = true
            )
            UiStyle.MATERIAL -> WidgetStyle(
                layout = R.layout.widget_schedule_material,
                rowLayout = R.layout.widget_row_material,
                text = R.color.material_text,
                textSecondary = R.color.material_text_secondary,
                textPast = R.color.material_text_past,
                accent = R.color.material_accent,
                bar = R.drawable.widget_bar_material,
                barPast = R.drawable.widget_bar_past_material,
                rowPlain = R.drawable.widget_row_plain_material,
                rowCurrent = R.drawable.widget_row_current_material,
                titlePrefix = "",
                titleUppercase = false
            )
        }
    }
}
