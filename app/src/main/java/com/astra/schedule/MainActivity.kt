package com.astra.schedule

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.astra.schedule.data.Habit
import com.astra.schedule.data.Homework
import com.astra.schedule.data.Lesson
import com.astra.schedule.data.ScheduleBackup
import com.astra.schedule.data.ScheduleRepository
import com.astra.schedule.data.UiStyle
import com.astra.schedule.notify.HabitReminderScheduler
import com.astra.schedule.notify.LessonNotifier
import com.astra.schedule.notify.ReminderScheduler
import com.astra.schedule.ui.HabitAdapter
import com.astra.schedule.ui.HomeworkAdapter
import com.astra.schedule.ui.LessonAdapter
import com.astra.schedule.ui.LessonPalette
import com.astra.schedule.util.ScheduleParser
import com.astra.schedule.util.TimeUtils
import com.astra.schedule.util.XlsxReader
import com.astra.schedule.util.XlsxScheduleMapper
import com.astra.schedule.widget.WidgetUpdater
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.slider.Slider
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private companion object {
        const val KEY_PAGE = "page"
        const val ACTION_NEW_LESSON = "com.astra.schedule.NEW_LESSON"
        const val ACTION_IMPORT_XLSX = "com.astra.schedule.IMPORT_XLSX"
    }

    private lateinit var adapter: LessonAdapter
    private lateinit var emptyView: View
    private lateinit var dayChips: ChipGroup
    private lateinit var headerSubtitle: TextView
    private lateinit var btnWeek: MaterialButton
    private lateinit var btnGroup: MaterialButton
    private val chipViews = mutableListOf<Chip>()
    private var selectedDay = TimeUtils.todayIsoDay()

    private val lessonTypes = arrayOf("Лекция", "Практика", "Лабораторная", "Семинар", "Зачёт", "Экзамен")

    // -------- состояние вкладки «Импорт»
    private lateinit var pageSchedule: View
    private lateinit var pageImport: View
    private lateinit var pageStyle: View
    private lateinit var pageHomework: View
    private lateinit var pageHabits: View
    private lateinit var homeworkAdapter: HomeworkAdapter
    private lateinit var habitAdapter: HabitAdapter
    private lateinit var homeworkEmpty: View
    private lateinit var habitsEmpty: View
    private lateinit var bottomNav: BottomNavigationView
    private lateinit var displayTypeface: Typeface
    private lateinit var cardFile: MaterialCardView
    private lateinit var txtFileName: TextView
    private lateinit var spinnerSheet: Spinner
    private lateinit var groupMode: RadioGroup
    private lateinit var gridConfig: View
    private lateinit var rowsConfig: View
    private lateinit var tableConfig: LinearLayout
    private lateinit var spinnerDayRow: Spinner
    private lateinit var spinnerTimeCol: Spinner
    private lateinit var spinnerDayCol: Spinner
    private lateinit var spinnerTimeRow: Spinner
    private lateinit var txtPreview: TextView
    private lateinit var lblPreview: TextView
    private lateinit var btnDetect: MaterialButton
    private lateinit var txtResult: TextView
    private lateinit var resultActions: View

    private var importFile: File? = null
    private var importSheets: List<String> = emptyList()
    private var importRows: List<List<String>> = emptyList()
    private val columnSpinners = linkedMapOf<String, Spinner>()
    private var lastLessons: List<Lesson> = emptyList()
    private var suppressAuto = false

    // -------- карточка «сейчас / следующая пара»
    private lateinit var statusLabel: TextView
    private lateinit var statusSubject: TextView
    private lateinit var statusMeta: TextView
    private lateinit var statusProgress: LinearProgressIndicator

    // -------- уведомления
    private lateinit var switchStatusNotif: SwitchMaterial
    private lateinit var switchReminders: SwitchMaterial
    private lateinit var switchHabitReminders: SwitchMaterial
    private lateinit var reminderLeadBox: View
    private lateinit var sliderReminderLead: Slider
    private lateinit var txtReminderLead: TextView
    private var pendingNotifAction: (() -> Unit)? = null

    private val pickXlsx = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) loadXlsx(uri)
    }

    private val pickBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importBackup(uri)
    }

    private val createBackup = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) exportBackup(uri)
    }

    private val askNotifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            ScheduleRepository.setNotifAsked(this, true)
            val action = pendingNotifAction
            pendingNotifAction = null
            if (granted) {
                action?.invoke()
                HabitReminderScheduler.reschedule(this)
            } else {
                // Разрешение не дали — возвращаем переключатели в реальное состояние.
                switchStatusNotif.isChecked = false
                switchReminders.isChecked = false
                switchHabitReminders.isChecked = false
                Toast.makeText(this, R.string.notif_permission_denied, Toast.LENGTH_LONG).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(themeRes(ScheduleRepository.style(this)))
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayShowTitleEnabled(false)

        headerSubtitle = findViewById(R.id.header_subtitle)
        emptyView = findViewById(R.id.empty_view)
        dayChips = findViewById(R.id.day_chips)
        statusLabel = findViewById(R.id.status_label)
        statusSubject = findViewById(R.id.status_subject)
        statusMeta = findViewById(R.id.status_meta)
        statusProgress = findViewById(R.id.status_progress)

        adapter = LessonAdapter(
            onClick = { showLessonDialog(it) },
            onLongClick = { confirmDelete(it) }
        )
        findViewById<RecyclerView>(R.id.lesson_list).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = this@MainActivity.adapter
        }

        findViewById<ExtendedFloatingActionButton>(R.id.fab).setOnClickListener {
            showLessonDialog(null)
        }

        bindImportPage()
        bindStylePage()
        bindNotificationSettings()
        bindHomeworkPage()
        bindHabitPage()
        bindBottomNav()
        setupWeekBar()
        applyTypography()

        buildDayChips()
        refresh()
        updateWidget()
        HabitReminderScheduler.reschedule(this)
        restorePage(savedInstanceState)
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** Ярлыки приложения и переход из уведомления. */
    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            ACTION_NEW_LESSON -> {
                bottomNav.selectedItemId = R.id.nav_schedule
                showLessonDialog(null)
            }
            ACTION_IMPORT_XLSX -> bottomNav.selectedItemId = R.id.nav_import
            else -> {
                val id = intent.getLongExtra("lesson_id", 0L)
                if (id <= 0L) return
                val lesson = ScheduleRepository.load(this).firstOrNull { it.id == id } ?: return
                selectedDay = lesson.day
                buildDayChips()
                refresh()
                bottomNav.selectedItemId = R.id.nav_schedule
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    // ============================================================ Навигация

    private fun bindBottomNav() {
        bottomNav = findViewById(R.id.bottom_nav)
        pageSchedule = findViewById(R.id.page_schedule)
        pageImport = findViewById(R.id.page_import)
        pageStyle = findViewById(R.id.page_style)
        pageHomework = findViewById(R.id.page_homework)
        pageHabits = findViewById(R.id.page_habits)
        bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_schedule, R.id.nav_homework, R.id.nav_habits,
                R.id.nav_import, R.id.nav_style -> {
                    showPage(item.itemId)
                    true
                }
                else -> false
            }
        }
    }

    private fun showPage(itemId: Int) {
        pageSchedule.visibility = if (itemId == R.id.nav_schedule) View.VISIBLE else View.GONE
        pageHomework.visibility = if (itemId == R.id.nav_homework) View.VISIBLE else View.GONE
        pageHabits.visibility = if (itemId == R.id.nav_habits) View.VISIBLE else View.GONE
        pageImport.visibility = if (itemId == R.id.nav_import) View.VISIBLE else View.GONE
        pageStyle.visibility = if (itemId == R.id.nav_style) View.VISIBLE else View.GONE
        if (itemId == R.id.nav_homework) refreshHomework()
        if (itemId == R.id.nav_habits) refreshHabits()
    }

    private fun currentPage(): Int = when {
        ::pageStyle.isInitialized && pageStyle.visibility == View.VISIBLE -> R.id.nav_style
        ::pageImport.isInitialized && pageImport.visibility == View.VISIBLE -> R.id.nav_import
        ::pageHabits.isInitialized && pageHabits.visibility == View.VISIBLE -> R.id.nav_habits
        ::pageHomework.isInitialized && pageHomework.visibility == View.VISIBLE -> R.id.nav_homework
        else -> R.id.nav_schedule
    }

    /** После recreate() (смена стиля) остаёмся на той же вкладке. */
    private fun restorePage(savedInstanceState: Bundle?) {
        val page = savedInstanceState?.getInt(KEY_PAGE) ?: R.id.nav_schedule
        if (page != R.id.nav_schedule) bottomNav.selectedItemId = page
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_PAGE, currentPage())
    }

    // ============================================================ Стиль

    private fun bindStylePage() {
        val cards = mapOf(
            UiStyle.NOTHING to R.id.card_style_nothing,
            UiStyle.DETROIT to R.id.card_style_detroit,
            UiStyle.CYBERPUNK to R.id.card_style_cyberpunk,
            UiStyle.MATERIAL to R.id.card_style_material
        )
        for ((style, id) in cards) {
            findViewById<View>(id).setOnClickListener { selectStyle(style) }
        }

        val switch = findViewById<SwitchMaterial>(R.id.switch_show_time)
        switch.isChecked = ScheduleRepository.showTime(this)
        switch.setOnCheckedChangeListener { _, checked ->
            ScheduleRepository.setShowTime(this, checked)
            updateWidget()
        }

        highlightStyle()
    }

    private fun highlightStyle() {
        val active = ScheduleRepository.style(this)
        val styles = mapOf(
            UiStyle.NOTHING to (R.id.card_style_nothing to R.id.style_nothing_check),
            UiStyle.DETROIT to (R.id.card_style_detroit to R.id.style_detroit_check),
            UiStyle.CYBERPUNK to (R.id.card_style_cyberpunk to R.id.style_cyberpunk_check),
            UiStyle.MATERIAL to (R.id.card_style_material to R.id.style_material_check)
        )
        for ((style, pair) in styles) {
            val (cardId, checkId) = pair
            findViewById<View>(checkId).visibility =
                if (style == active) View.VISIBLE else View.GONE
            findViewById<MaterialCardView>(cardId).strokeColor =
                attrColor(if (style == active) R.attr.uiAccent else R.attr.uiStroke)
        }
    }

    private fun selectStyle(style: UiStyle) {
        if (ScheduleRepository.style(this) == style) return
        ScheduleRepository.setStyle(this, style)
        updateWidget()
        recreate()
    }

    // ============================================================ Уведомления

    private fun bindNotificationSettings() {
        switchStatusNotif = findViewById(R.id.switch_status_notif)
        switchReminders = findViewById(R.id.switch_reminders)
        reminderLeadBox = findViewById(R.id.reminder_lead_box)
        sliderReminderLead = findViewById(R.id.slider_reminder_lead)
        txtReminderLead = findViewById(R.id.txt_reminder_lead)

        switchStatusNotif.isChecked = ScheduleRepository.statusNotification(this)
        switchStatusNotif.setOnCheckedChangeListener { _, checked ->
            if (checked) {
                ensureNotifPermission {
                    ScheduleRepository.setStatusNotification(this, true)
                    LessonNotifier.update(this)
                }
            } else {
                ScheduleRepository.setStatusNotification(this, false)
                LessonNotifier.update(this)
            }
        }

        switchReminders.isChecked = ScheduleRepository.remindersEnabled(this)
        switchReminders.setOnCheckedChangeListener { _, checked ->
            if (checked) {
                ensureNotifPermission {
                    ScheduleRepository.setRemindersEnabled(this, true)
                    ReminderScheduler.reschedule(this, force = true)
                    reminderLeadBox.visibility = View.VISIBLE
                }
            } else {
                ScheduleRepository.setRemindersEnabled(this, false)
                ReminderScheduler.reschedule(this, force = true)
                reminderLeadBox.visibility = View.GONE
            }
        }

        switchHabitReminders = findViewById(R.id.switch_habit_reminders)
        switchHabitReminders.isChecked = ScheduleRepository.habitReminders(this)
        switchHabitReminders.setOnCheckedChangeListener { _, checked ->
            if (checked) {
                ensureNotifPermission {
                    ScheduleRepository.setHabitReminders(this, true)
                    HabitReminderScheduler.reschedule(this)
                }
            } else {
                ScheduleRepository.setHabitReminders(this, false)
                HabitReminderScheduler.reschedule(this)
            }
        }

        val lead = (((ScheduleRepository.reminderLead(this) + 2) / 5) * 5).coerceIn(5, 60)
        sliderReminderLead.value = lead.toFloat()
        txtReminderLead.text = getString(R.string.minutes_value, lead)
        reminderLeadBox.visibility =
            if (ScheduleRepository.remindersEnabled(this) && LessonNotifier.canPost(this))
                View.VISIBLE else View.GONE

        sliderReminderLead.addOnChangeListener { _, value, fromUser ->
            if (!fromUser) return@addOnChangeListener
            txtReminderLead.text = getString(R.string.minutes_value, value.toInt())
            ScheduleRepository.setReminderLead(this, value.toInt())
            ReminderScheduler.reschedule(this, force = true)
        }
    }

    /** Показывает системный запрос уведомлений (Android 13+) и выполняет действие. */
    private fun ensureNotifPermission(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            pendingNotifAction = action
            askNotifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
    }

    private fun themeRes(style: UiStyle): Int = when (style) {
        UiStyle.NOTHING -> R.style.Theme_Schedule
        UiStyle.DETROIT -> R.style.Theme_Schedule_Detroit
        UiStyle.CYBERPUNK -> R.style.Theme_Schedule_Cyberpunk
        UiStyle.MATERIAL -> R.style.Theme_Schedule_Material
    }

    private fun displayFont(style: UiStyle): Typeface = when (style) {
        // Точечная матрица NothingOS: синтетический bold размывает точки.
        UiStyle.NOTHING ->
            ResourcesCompat.getFont(this, R.font.nothing_dots) ?: Typeface.DEFAULT_BOLD
        UiStyle.DETROIT -> Typeface.create(
            ResourcesCompat.getFont(this, R.font.russo_one) ?: Typeface.DEFAULT_BOLD,
            Typeface.BOLD
        )
        UiStyle.CYBERPUNK -> Typeface.create(
            ResourcesCompat.getFont(this, R.font.jetbrains_mono) ?: Typeface.MONOSPACE,
            Typeface.BOLD
        )
        // Material 3: Roboto Medium для дисплейных строк, Roboto для текста.
        UiStyle.MATERIAL -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun bodyFont(style: UiStyle): Typeface = when (style) {
        UiStyle.NOTHING -> Typeface.DEFAULT
        UiStyle.DETROIT -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
        UiStyle.CYBERPUNK ->
            ResourcesCompat.getFont(this, R.font.jetbrains_mono) ?: Typeface.MONOSPACE
        UiStyle.MATERIAL -> Typeface.create("sans-serif", Typeface.NORMAL)
    }

    /** Шрифты стиля: display — заголовки/время, body — вторичный текст. */
    private fun applyTypography() {
        val style = ScheduleRepository.style(this)
        val display = displayFont(style)
        val body = bodyFont(style)
        displayTypeface = display

        val displayIds = listOf(
            R.id.header_title,
            R.id.fab,
            R.id.style_title,
            R.id.style_nothing_name,
            R.id.style_detroit_name,
            R.id.style_cyberpunk_name,
            R.id.style_material_name,
            R.id.style_show_time_title,
            R.id.homework_title,
            R.id.habits_title
        )
        val bodyIds = listOf(
            R.id.header_subtitle,
            R.id.style_subtitle,
            R.id.style_nothing_desc,
            R.id.style_detroit_desc,
            R.id.style_cyberpunk_desc,
            R.id.style_material_desc,
            R.id.style_show_time_summary,
            R.id.homework_subtitle,
            R.id.habits_subtitle
        )
        displayIds.forEach { findViewById<TextView>(it).typeface = display }
        bodyIds.forEach { findViewById<TextView>(it).typeface = body }

        btnWeek.typeface = display
        btnGroup.typeface = display

        // Заголовок шапки: у Detroit — капсом, у Cyberpunk — терминальная строка.
        val header = findViewById<TextView>(R.id.header_title)
        val rawTitle = getString(R.string.header_title)
        header.text = when (style) {
            UiStyle.DETROIT -> rawTitle.uppercase()
            UiStyle.CYBERPUNK -> "// ${rawTitle.uppercase()}"
            UiStyle.NOTHING, UiStyle.MATERIAL -> rawTitle
        }
        header.letterSpacing = when (style) {
            UiStyle.NOTHING -> 0.01f
            UiStyle.DETROIT -> 0.1f
            UiStyle.CYBERPUNK -> 0.04f
            UiStyle.MATERIAL -> 0f
        }
        // Неоновое свечение заголовка — только в Cyberpunk.
        if (style == UiStyle.CYBERPUNK) {
            header.setTextColor(attrColor(R.attr.uiAccent))
            header.setShadowLayer(dp(14f), 0f, 0f, 0x99FCEE0A.toInt())
        } else {
            header.setTextColor(attrColor(R.attr.uiText))
            header.setShadowLayer(0f, 0f, 0f, 0)
        }

        // Заголовок вкладки «Стиль» — тоже как строка терминала.
        findViewById<TextView>(R.id.style_title).text =
            if (style == UiStyle.CYBERPUNK) "// ${getString(R.string.style_title).uppercase()}"
            else getString(R.string.style_title)

        // Форма FAB и чипов повторяет геометрию стиля.
        findViewById<ExtendedFloatingActionButton>(R.id.fab).cornerRadius = dp(smallRadius(style)).toInt()

        adapter.style = style
        adapter.displayTypeface = display
        adapter.bodyTypeface = body

        if (::homeworkAdapter.isInitialized) {
            homeworkAdapter.style = style
            homeworkAdapter.displayTypeface = display
            homeworkAdapter.bodyTypeface = body
        }
        if (::habitAdapter.isInitialized) {
            habitAdapter.style = style
            habitAdapter.displayTypeface = display
            habitAdapter.bodyTypeface = body
        }
    }

    /** Радиус мелких элементов: чипы, кнопки, бейджи. */
    private fun smallRadius(style: UiStyle): Float = when (style) {
        UiStyle.NOTHING -> 20f
        UiStyle.DETROIT -> 0f
        UiStyle.CYBERPUNK -> 0f
        UiStyle.MATERIAL -> 16f
    }

    /** Значение цветового атрибута активной темы. */
    private fun attrColor(attr: Int): Int {
        val value = TypedValue()
        if (!theme.resolveAttribute(attr, value, true)) return 0
        return if (value.resourceId != 0) {
            ContextCompat.getColor(this, value.resourceId)
        } else {
            value.data
        }
    }

    // ============================================================ Расписание

    private fun setupWeekBar() {
        btnWeek = findViewById(R.id.btn_week)
        btnGroup = findViewById(R.id.btn_group)
        btnWeek.setOnClickListener { cycleWeek() }
        btnGroup.setOnClickListener { pickGroup() }
        updateWeekBar()
    }

    private fun updateWeekBar() {
        ScheduleRepository.setDefaultAnchorIfMissing(this)
        val week = ScheduleRepository.activeWeek(this)
        val cycle = ScheduleRepository.cycleWeeks(this)
        val suffix = if (cycle > 2) "/$cycle" else ""
        btnWeek.text = if (ScheduleRepository.isAutoWeek(this)) {
            "Неделя $week$suffix · авто"
        } else {
            "Неделя $week$suffix"
        }
        val group = ScheduleRepository.activeGroup(this)
        btnGroup.text = if (group.isBlank()) "Все группы" else group
    }

    private fun cycleWeek() {
        val cycle = ScheduleRepository.cycleWeeks(this)
        val next = when (val current = ScheduleRepository.weekOverride(this)) {
            0 -> 1
            in 1 until cycle -> current + 1
            else -> 0
        }
        ScheduleRepository.setWeekOverride(this, next)
        updateWeekBar()
        refresh()
        updateWidget()
    }

    private fun pickGroup() {
        val groups = ScheduleRepository.groups(this)
        val items = mutableListOf("Все группы")
        items.addAll(groups)
        val current = ScheduleRepository.activeGroup(this)
        val checked = items.indexOf(current).coerceAtLeast(0)

        MaterialAlertDialogBuilder(this)
            .setTitle("Группа")
            .setSingleChoiceItems(items.toTypedArray(), checked) { dialog, which ->
                ScheduleRepository.setActiveGroup(this, if (which == 0) "" else items[which])
                dialog.dismiss()
                updateWeekBar()
                refresh()
                updateWidget()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun buildDayChips() {
        dayChips.removeAllViews()
        chipViews.clear()
        dayChips.isSingleSelection = true

        for (day in 1..7) {
            val chip = Chip(this).apply {
                isCheckable = true
                isClickable = true
                isChipIconVisible = false
                isCheckedIconVisible = false
                isAllCaps = ScheduleRepository.style(this@MainActivity) == UiStyle.DETROIT ||
                    ScheduleRepository.style(this@MainActivity) == UiStyle.CYBERPUNK
                chipStrokeWidth = dp(1f)
                chipStrokeColor = ContextCompat.getColorStateList(this@MainActivity, R.color.chip_stroke)
                chipBackgroundColor = ContextCompat.getColorStateList(this@MainActivity, R.color.chip_bg)
                setTextColor(ContextCompat.getColorStateList(this@MainActivity, R.color.chip_text))
                shapeAppearanceModel = shapeAppearanceModel.toBuilder()
                    .setAllCornerSizes(dp(smallRadius(ScheduleRepository.style(this@MainActivity))))
                    .build()
                textSize = 14f
                typeface = displayTypeface
                setEnsureMinTouchTargetSize(false)
                chipMinHeight = dp(38f)
                text = TimeUtils.dayName(day, short = true)
                setOnClickListener {
                    selectedDay = day
                    refresh()
                }
            }
            dayChips.addView(chip)
            chipViews.add(chip)
        }
        chipViews.getOrNull(selectedDay - 1)?.isChecked = true
    }

    private fun refresh() {
        updateWeekBar()
        val week = ScheduleRepository.activeWeek(this)
        val group = ScheduleRepository.activeGroup(this)
        val all = ScheduleRepository.load(this)
        fun visible(l: Lesson): Boolean {
            if (l.week != 0 && l.week != week) return false
            if (group.isNotBlank() && l.group.isNotBlank() && l.group != group) return false
            return true
        }
        val shown = all.filter { visible(it) }
        val counts = (1..7).associateWith { day -> shown.count { it.day == day } }

        chipViews.forEachIndexed { index, chip ->
            val day = index + 1
            val count = counts[day] ?: 0
            chip.text = if (count > 0) {
                "${TimeUtils.dayName(day, short = true)} · $count"
            } else {
                TimeUtils.dayName(day, short = true)
            }
            val shouldCheck = day == selectedDay
            if (chip.isChecked != shouldCheck) chip.isChecked = shouldCheck
        }

        val lessons = shown.filter { it.day == selectedDay }.sortedBy { it.startMin }
        adapter.items = lessons
        emptyView.visibility = if (lessons.isEmpty()) View.VISIBLE else View.GONE
        updateStatusCard(shown)

        headerSubtitle.text = buildString {
            append(TimeUtils.dayName(selectedDay))
            append(", ")
            append(dateForDay(selectedDay))
            append(" · ")
            append(if (lessons.isEmpty()) "нет пар" else "${lessons.size} ${plural(lessons.size)}")
        }.let {
            if (ScheduleRepository.style(this) == UiStyle.CYBERPUNK) "> ${it.uppercase()}" else it
        }

        if (::homeworkAdapter.isInitialized) refreshHomework()
        if (::habitAdapter.isInitialized) refreshHabits()
    }

    private fun dateForDay(day: Int): String {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, day - TimeUtils.todayIsoDay())
        return SimpleDateFormat("d MMMM", Locale("ru")).format(cal.time)
    }

    private fun plural(n: Int): String {
        val mod10 = n % 10
        val mod100 = n % 100
        return when {
            mod10 == 1 && mod100 != 11 -> "пара"
            mod10 in 2..4 && mod100 !in 12..14 -> "пары"
            else -> "пар"
        }
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    private fun updateWidget() {
        WidgetUpdater.refreshAll(this)
    }

    /** Карточка сверху: что идёт сейчас или что будет дальше. */
    private fun updateStatusCard(shown: List<Lesson>) {
        val today = TimeUtils.todayIsoDay()
        val now = TimeUtils.nowMinutes()
        val todayLessons = shown.filter { it.day == today }.sortedBy { it.startMin }
        val current = todayLessons.firstOrNull { now >= it.startMin && now < it.endMin }
        val next = todayLessons.firstOrNull { it.startMin > now }

        val (label, lesson, prefix) = when {
            current != null -> Triple(getString(R.string.now_title), current, "")
            next != null -> Triple(
                getString(R.string.next_title),
                next,
                getString(R.string.status_in, TimeUtils.duration(next.startMin - now))
            )
            else -> Triple(getString(R.string.free_now), null, "")
        }

        statusLabel.text = label
        statusSubject.text = lesson?.subject.orEmpty()
        statusMeta.text = lesson?.let { l ->
            buildString {
                if (prefix.isNotBlank()) append(prefix).append(" · ")
                append(TimeUtils.range(l.start, l.end))
                if (l.room.isNotBlank()) append(" · ауд. ").append(l.room)
                if (l.teacher.isNotBlank()) append(" · ").append(l.teacher)
            }
        }.orEmpty()

        if (current != null) {
            val total = current.durationMin.coerceAtLeast(1)
            val passed = (now - current.startMin).coerceIn(0, total)
            statusProgress.visibility = View.VISIBLE
            statusProgress.progress = passed * 100 / total
        } else {
            statusProgress.visibility = View.GONE
        }
    }

    // ============================================================ Бэкап

    private fun exportBackup(uri: Uri) {
        val ok = runCatching {
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(ScheduleBackup.toJson(this).toByteArray(Charsets.UTF_8))
            } ?: throw IllegalStateException("no stream")
        }.isSuccess
        Toast.makeText(
            this,
            if (ok) R.string.backup_export_done else R.string.backup_failed,
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun importBackup(uri: Uri) {
        val backup = runCatching {
            val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: throw IllegalStateException("no stream")
            ScheduleBackup.parse(text)
        }.getOrNull()

        if (backup == null ||
            (backup.lessons.isEmpty() && backup.homework.isNullOrEmpty() && backup.habits.isNullOrEmpty())
        ) {
            Toast.makeText(this, R.string.backup_import_failed, Toast.LENGTH_LONG).show()
            return
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.backup_import)
            .setMessage(R.string.backup_replace_question)
            .setPositiveButton(R.string.replace) { _, _ -> applyBackup(backup, replace = true) }
            .setNeutralButton(R.string.add) { _, _ -> applyBackup(backup, replace = false) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun applyBackup(backup: ScheduleBackup.Backup, replace: Boolean) {
        ScheduleBackup.restore(this, backup, replace)
        refresh()
        refreshHomework()
        refreshHabits()
        updateWidget()
        HabitReminderScheduler.reschedule(this)
        Toast.makeText(
            this,
            getString(R.string.backup_import_done, backup.lessons.size),
            Toast.LENGTH_SHORT
        ).show()
    }

    // ============================================================ Меню

    override fun onCreateOptionsMenu(menu: android.view.Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: android.view.MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_search -> {
                showSearchDialog()
                true
            }
            R.id.action_share -> {
                shareSchedule()
                true
            }
            R.id.action_exams -> {
                showExams()
                true
            }
            R.id.action_cycle -> {
                showCycleDialog()
                true
            }
            R.id.action_import_xlsx -> {
                bottomNav.selectedItemId = R.id.nav_import
                true
            }
            R.id.action_import -> {
                showImportTextDialog()
                true
            }
            R.id.action_clear -> {
                confirmClearAll()
                true
            }
            R.id.action_export_backup -> {
                val name = "schedule-" +
                    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Calendar.getInstance().time) +
                    ".json"
                createBackup.launch(name)
                true
            }
            R.id.action_import_backup -> {
                pickBackup.launch(arrayOf("application/json", "text/plain", "*/*"))
                true
            }
            R.id.action_crash_log -> {
                showCrashLog()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun showCrashLog() {
        val file = File(filesDir, "last_crash.txt")
        val text = if (file.exists()) {
            runCatching { file.readText() }.getOrDefault("Не удалось прочитать лог")
        } else getString(R.string.no_crash)

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.crash_log)
            .setMessage(text)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    // ============================================================ Поиск, шаринг, сессия, цикл

    private fun showSearchDialog() {
        val view = layoutInflater.inflate(R.layout.dialog_search, null)
        val input = view.findViewById<TextInputEditText>(R.id.search_input)
        val results = view.findViewById<TextView>(R.id.search_results)

        fun render(query: String) {
            val q = query.trim().lowercase()
            if (q.isEmpty()) {
                results.text = getString(R.string.search_hint)
                return
            }
            val week = ScheduleRepository.activeWeek(this)
            val group = ScheduleRepository.activeGroup(this)
            val found = ScheduleRepository.load(this)
                .filter { it.week == 0 || it.week == week }
                .filter { group.isBlank() || it.group.isBlank() || it.group == group }
                .filter { lesson ->
                    listOf(lesson.subject, lesson.room, lesson.teacher, lesson.group, lesson.note, lesson.type)
                        .any { it.lowercase().contains(q) }
                }
                .sortedWith(compareBy({ it.day }, { it.startMin }))
            results.text = if (found.isEmpty()) {
                getString(R.string.search_empty)
            } else {
                found.joinToString("\n\n") { lesson ->
                    buildString {
                        append(TimeUtils.dayName(lesson.day)).append(" · ")
                        append(TimeUtils.range(lesson.start, lesson.end))
                        if (lesson.week != 0) {
                            append(" · ").append(getString(R.string.week_n, lesson.week))
                        }
                        append("\n").append(lesson.subject)
                        if (lesson.room.isNotBlank()) append(" · ауд. ").append(lesson.room)
                    }
                }
            }
        }

        input.doAfterTextChanged { render(it?.toString().orEmpty()) }
        render("")

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.search_title)
            .setView(view)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun shareSchedule() {
        val lessons = ScheduleRepository.load(this)
        if (lessons.isEmpty()) {
            Toast.makeText(this, R.string.share_empty, Toast.LENGTH_SHORT).show()
            return
        }
        val text = buildString {
            append(getString(R.string.share_title)).append("\n")
            val weeks = lessons.map { it.week }.distinct().sorted()
            for (week in weeks) {
                if (weeks.size > 1) {
                    append("\n")
                    append(
                        if (week == 0) getString(R.string.week_every)
                        else getString(R.string.week_n, week)
                    )
                    append("\n")
                }
                for (day in 1..7) {
                    val list = lessons
                        .filter { it.week == week && it.day == day }
                        .sortedBy { it.startMin }
                    if (list.isEmpty()) continue
                    append("\n").append(TimeUtils.dayName(day)).append("\n")
                    list.forEach { lesson ->
                        append("  ").append(lesson.start).append("–").append(lesson.end).append("  ")
                        if (lesson.group.isNotBlank()) append(lesson.group).append(": ")
                        append(lesson.subject)
                        if (lesson.room.isNotBlank()) append(" · ауд. ").append(lesson.room)
                        append("\n")
                    }
                }
            }
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, getString(R.string.share_title))
            putExtra(Intent.EXTRA_TEXT, text.trim())
        }
        startActivity(Intent.createChooser(send, getString(R.string.share_chooser)))
    }

    private fun showExams() {
        val exams = ScheduleRepository.exams(this)
        val message = if (exams.isEmpty()) {
            getString(R.string.exams_empty)
        } else {
            exams.joinToString("\n\n") { lesson ->
                buildString {
                    append(TimeUtils.dayName(lesson.day)).append(", ")
                    append(TimeUtils.range(lesson.start, lesson.end))
                    append("\n").append(lesson.subject)
                    if (lesson.type.isNotBlank()) append(" · ").append(lesson.type)
                    if (lesson.room.isNotBlank()) append(" · ауд. ").append(lesson.room)
                }
            }
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.exams_title)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun showCycleDialog() {
        val current = ScheduleRepository.cycleWeeks(this)
        val items = arrayOf(
            getString(R.string.cycle_2),
            getString(R.string.cycle_3),
            getString(R.string.cycle_4)
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.cycle_title)
            .setSingleChoiceItems(items, (current - 2).coerceIn(0, 2)) { dialog, which ->
                val weeks = which + 2
                ScheduleRepository.setCycleWeeks(this, weeks)
                if (ScheduleRepository.weekOverride(this) > weeks) {
                    ScheduleRepository.setWeekOverride(this, 0)
                }
                dialog.dismiss()
                refresh()
                updateWidget()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // ============================================================ Диалог пары

    private fun showLessonDialog(existing: Lesson?) {
        val view = layoutInflater.inflate(R.layout.dialog_lesson, null)

        val subjectLayout = view.findViewById<TextInputLayout>(R.id.input_subject_layout)
        val inputSubject = view.findViewById<TextInputEditText>(R.id.input_subject)
        val inputRoom = view.findViewById<TextInputEditText>(R.id.input_room)
        val inputTeacher = view.findViewById<TextInputEditText>(R.id.input_teacher)
        val inputType = view.findViewById<MaterialAutoCompleteTextView>(R.id.input_type)
        val inputStart = view.findViewById<TextInputEditText>(R.id.input_start)
        val inputEnd = view.findViewById<TextInputEditText>(R.id.input_end)
        val daySpinner = view.findViewById<Spinner>(R.id.input_day)
        val weekSpinner = view.findViewById<Spinner>(R.id.input_week)
        val inputGroup = view.findViewById<TextInputEditText>(R.id.input_group)
        val inputNote = view.findViewById<TextInputEditText>(R.id.input_note)
        val switchReplaced = view.findViewById<SwitchMaterial>(R.id.switch_replaced)
        val colorRow = view.findViewById<LinearLayout>(R.id.lesson_colors)
        val btnDelete = view.findViewById<MaterialButton>(R.id.btn_delete)
        val btnCancel = view.findViewById<MaterialButton>(R.id.btn_cancel)
        val btnSave = view.findViewById<MaterialButton>(R.id.btn_save)

        inputType.setSimpleItems(arrayOf("—") + lessonTypes)
        inputType.setText(existing?.type?.takeIf { it.isNotBlank() } ?: "—", false)

        daySpinner.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item, TimeUtils.FULL_DAYS
        )

        val cycle = ScheduleRepository.cycleWeeks(this)
        val weekOptions = buildList {
            add(getString(R.string.week_every))
            for (w in 1..cycle) add(getString(R.string.week_n, w))
        }
        weekSpinner.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item, weekOptions
        )

        var color = 0

        if (existing != null) {
            inputSubject.setText(existing.subject)
            inputRoom.setText(existing.room)
            inputTeacher.setText(existing.teacher)
            inputStart.setText(existing.start)
            inputEnd.setText(existing.end)
            daySpinner.setSelection((existing.day - 1).coerceIn(0, 6))
            weekSpinner.setSelection(existing.week.coerceIn(0, weekOptions.lastIndex))
            inputGroup.setText(existing.group)
            inputNote.setText(existing.note)
            switchReplaced.isChecked = existing.replaced
            color = existing.color
            btnDelete.visibility = View.VISIBLE
        } else {
            inputStart.setText("09:00")
            inputEnd.setText("10:30")
            daySpinner.setSelection((selectedDay - 1).coerceIn(0, 6))
        }
        buildColorRow(colorRow, color) { color = it }

        inputStart.setOnClickListener { pickTime(inputStart) }
        inputEnd.setOnClickListener { pickTime(inputEnd) }

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(if (existing == null) R.string.add_lesson else R.string.edit_lesson)
            .setView(view)
            .setCancelable(true)
            .create()

        btnCancel.setOnClickListener { dialog.dismiss() }

        btnDelete.setOnClickListener {
            if (existing != null) {
                ScheduleRepository.delete(this, existing.id)
                dialog.dismiss()
                refresh()
                updateWidget()
            }
        }

        btnSave.setOnClickListener {
            val subject = inputSubject.text?.toString()?.trim().orEmpty()
            if (subject.isEmpty()) {
                subjectLayout.error = getString(R.string.subject_required)
                inputSubject.requestFocus()
                return@setOnClickListener
            }
            subjectLayout.error = null

            var start = inputStart.text?.toString()?.trim().orEmpty()
            var end = inputEnd.text?.toString()?.trim().orEmpty()
            if (!start.matches(Regex("\\d{1,2}[:.]\\d{2}"))) start = "09:00"
            if (!end.matches(Regex("\\d{1,2}[:.]\\d{2}"))) end = "10:30"
            start = TimeUtils.fromMinutes(TimeUtils.toMinutes(start))
            end = TimeUtils.fromMinutes(TimeUtils.toMinutes(end))
            if (TimeUtils.toMinutes(end) <= TimeUtils.toMinutes(start)) {
                end = TimeUtils.fromMinutes(TimeUtils.toMinutes(start) + 90)
            }

            val type = inputType.text?.toString()?.trim().orEmpty().let { if (it == "—") "" else it }

            val lesson = Lesson(
                id = existing?.id ?: 0L,
                day = daySpinner.selectedItemPosition + 1,
                week = weekSpinner.selectedItemPosition.coerceIn(0, 4),
                group = inputGroup.text?.toString()?.trim().orEmpty(),
                start = start,
                end = end,
                subject = subject,
                room = inputRoom.text?.toString()?.trim().orEmpty(),
                teacher = inputTeacher.text?.toString()?.trim().orEmpty(),
                type = type,
                replaced = switchReplaced.isChecked,
                note = inputNote.text?.toString()?.trim().orEmpty(),
                color = color
            )

            ScheduleRepository.upsert(this, lesson)
            selectedDay = lesson.day
            dialog.dismiss()
            buildDayChips()
            refresh()
            updateWidget()
        }

        dialog.show()
    }

    private fun pickTime(target: TextInputEditText) {
        val current = TimeUtils.toMinutes(target.text?.toString().orEmpty())
        TimePickerDialog(
            this,
            { _, hour, minute -> target.setText(TimeUtils.fromMinutes(hour * 60 + minute)) },
            current / 60, current % 60, true
        ).show()
    }

    private fun confirmDelete(lesson: Lesson) {
        MaterialAlertDialogBuilder(this)
            .setMessage(R.string.delete_confirm)
            .setPositiveButton(R.string.delete) { _, _ ->
                ScheduleRepository.delete(this, lesson.id)
                refresh()
                updateWidget()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmClearAll() {
        MaterialAlertDialogBuilder(this)
            .setMessage(R.string.clear_confirm)
            .setPositiveButton(R.string.delete) { _, _ ->
                ScheduleRepository.clear(this)
                refresh()
                updateWidget()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // ============================================================ Домашние задания

    private fun bindHomeworkPage() {
        homeworkEmpty = findViewById(R.id.homework_empty)
        homeworkAdapter = HomeworkAdapter(
            onToggle = { item, checked ->
                ScheduleRepository.setHomeworkDone(this, item.id, checked)
                refreshHomework()
            },
            onClick = { showHomeworkDialog(it) },
            onLongClick = { item -> confirmDeleteHomework(item) }
        )
        findViewById<RecyclerView>(R.id.homework_list).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = homeworkAdapter
        }
        findViewById<ExtendedFloatingActionButton>(R.id.fab_homework)
            .setOnClickListener { showHomeworkDialog(null) }
        refreshHomework()
    }

    private fun refreshHomework() {
        if (!::homeworkAdapter.isInitialized) return
        val items = ScheduleRepository.sortedHomework(this)
        homeworkAdapter.items = items
        homeworkEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun confirmDeleteHomework(item: Homework) {
        MaterialAlertDialogBuilder(this)
            .setMessage(R.string.delete_confirm)
            .setPositiveButton(R.string.delete) { _, _ ->
                ScheduleRepository.deleteHomework(this, item.id)
                refreshHomework()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showHomeworkDialog(existing: Homework?) {
        val view = layoutInflater.inflate(R.layout.dialog_homework, null)
        val subjectLayout = view.findViewById<TextInputLayout>(R.id.hw_subject_layout)
        val subjectInput = view.findViewById<MaterialAutoCompleteTextView>(R.id.hw_subject)
        val taskInput = view.findViewById<TextInputEditText>(R.id.hw_task)
        val dueBtn = view.findViewById<MaterialButton>(R.id.hw_due_btn)
        val doneSwitch = view.findViewById<SwitchMaterial>(R.id.hw_done)
        val btnDelete = view.findViewById<MaterialButton>(R.id.hw_delete)
        val btnCancel = view.findViewById<MaterialButton>(R.id.hw_cancel)
        val btnSave = view.findViewById<MaterialButton>(R.id.hw_save)

        val subjects = ScheduleRepository.subjects(this)
        if (subjects.isNotEmpty()) subjectInput.setSimpleItems(subjects.toTypedArray())

        var due = existing?.due ?: 0L
        fun renderDue() {
            dueBtn.text = if (due > 0L) {
                getString(
                    R.string.hw_due_date,
                    SimpleDateFormat("d MMMM yyyy", Locale("ru")).format(Date(due))
                )
            } else {
                getString(R.string.hw_no_due)
            }
        }

        if (existing != null) {
            subjectInput.setText(existing.subject)
            taskInput.setText(existing.task)
            doneSwitch.isChecked = existing.done
            btnDelete.visibility = View.VISIBLE
        }
        renderDue()

        dueBtn.setOnClickListener {
            val cal = Calendar.getInstance().apply { if (due > 0L) timeInMillis = due }
            DatePickerDialog(
                this,
                { _, year, month, day ->
                    due = Calendar.getInstance().apply {
                        set(year, month, day, 0, 0, 0)
                        set(Calendar.MILLISECOND, 0)
                    }.timeInMillis
                    renderDue()
                },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
            ).show()
        }
        dueBtn.setOnLongClickListener {
            due = 0L
            renderDue()
            true
        }

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(if (existing == null) R.string.add_homework else R.string.edit_homework)
            .setView(view)
            .setCancelable(true)
            .create()

        btnCancel.setOnClickListener { dialog.dismiss() }
        btnDelete.setOnClickListener {
            if (existing != null) {
                ScheduleRepository.deleteHomework(this, existing.id)
                refreshHomework()
            }
            dialog.dismiss()
        }
        btnSave.setOnClickListener {
            val subject = subjectInput.text?.toString()?.trim().orEmpty()
            if (subject.isEmpty()) {
                subjectLayout.error = getString(R.string.subject_required)
                subjectInput.requestFocus()
                return@setOnClickListener
            }
            subjectLayout.error = null
            ScheduleRepository.upsertHomework(
                this,
                Homework(
                    id = existing?.id ?: 0L,
                    subject = subject,
                    task = taskInput.text?.toString()?.trim().orEmpty(),
                    due = due,
                    done = doneSwitch.isChecked
                )
            )
            dialog.dismiss()
            refreshHomework()
        }

        dialog.show()
    }

    // ============================================================ Привычки

    private fun bindHabitPage() {
        habitsEmpty = findViewById(R.id.habits_empty)
        habitAdapter = HabitAdapter(
            onToggle = { habit, checked ->
                val done = ScheduleRepository.isHabitDone(this, habit.id)
                if (done != checked) ScheduleRepository.toggleHabit(this, habit.id)
                refreshHabits()
            },
            onClick = { showHabitDialog(it) },
            onLongClick = { habit -> confirmDeleteHabit(habit) }
        )
        findViewById<RecyclerView>(R.id.habit_list).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = habitAdapter
        }
        findViewById<ExtendedFloatingActionButton>(R.id.fab_habit)
            .setOnClickListener { showHabitDialog(null) }
        refreshHabits()
    }

    private fun refreshHabits() {
        if (!::habitAdapter.isInitialized) return
        val items = ScheduleRepository.loadHabits(this)
        habitAdapter.items = items
        habitsEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun confirmDeleteHabit(habit: Habit) {
        MaterialAlertDialogBuilder(this)
            .setMessage(R.string.delete_confirm)
            .setPositiveButton(R.string.delete) { _, _ ->
                ScheduleRepository.deleteHabit(this, habit.id)
                HabitReminderScheduler.reschedule(this)
                refreshHabits()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showHabitDialog(existing: Habit?) {
        val view = layoutInflater.inflate(R.layout.dialog_habit, null)
        val nameLayout = view.findViewById<TextInputLayout>(R.id.habit_name_layout)
        val nameInput = view.findViewById<TextInputEditText>(R.id.habit_name)
        val timeBtn = view.findViewById<MaterialButton>(R.id.habit_time_btn)
        val colors = view.findViewById<LinearLayout>(R.id.habit_colors)
        val btnDelete = view.findViewById<MaterialButton>(R.id.habit_delete)
        val btnCancel = view.findViewById<MaterialButton>(R.id.habit_cancel)
        val btnSave = view.findViewById<MaterialButton>(R.id.habit_save)

        if (existing != null) {
            nameInput.setText(existing.name)
            btnDelete.visibility = View.VISIBLE
        }

        var time = existing?.time.orEmpty()
        var color = existing?.color ?: 0

        fun renderTime() {
            timeBtn.text = if (time.isBlank()) {
                getString(R.string.habit_no_time)
            } else {
                getString(R.string.habit_time_at, time)
            }
        }
        renderTime()

        timeBtn.setOnClickListener {
            val minutes = if (time.isBlank()) 20 * 60 else TimeUtils.toMinutes(time)
            TimePickerDialog(
                this,
                { _, hour, minute ->
                    time = TimeUtils.fromMinutes(hour * 60 + minute)
                    renderTime()
                },
                minutes / 60, minutes % 60, true
            ).show()
        }
        timeBtn.setOnLongClickListener {
            time = ""
            renderTime()
            true
        }

        buildColorRow(colors, color) { color = it }

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(if (existing == null) R.string.add_habit else R.string.edit_habit)
            .setView(view)
            .setCancelable(true)
            .create()

        btnCancel.setOnClickListener { dialog.dismiss() }
        btnDelete.setOnClickListener {
            if (existing != null) {
                ScheduleRepository.deleteHabit(this, existing.id)
                HabitReminderScheduler.reschedule(this)
                refreshHabits()
            }
            dialog.dismiss()
        }
        btnSave.setOnClickListener {
            val name = nameInput.text?.toString()?.trim().orEmpty()
            if (name.isEmpty()) {
                nameLayout.error = getString(R.string.habit_required)
                nameInput.requestFocus()
                return@setOnClickListener
            }
            nameLayout.error = null
            ScheduleRepository.upsertHabit(
                this,
                Habit(
                    id = existing?.id ?: 0L,
                    name = name,
                    time = time,
                    color = color
                )
            )
            HabitReminderScheduler.reschedule(this)
            dialog.dismiss()
            refreshHabits()
        }

        dialog.show()
    }

    /** Ряд цветных кружков для выбора метки. */
    private fun buildColorRow(
        container: LinearLayout,
        selected: Int,
        onPick: (Int) -> Unit
    ) {
        container.removeAllViews()
        val size = dp(32f).toInt()
        for (i in 0 until LessonPalette.size) {
            val fill = if (i == 0) attrColor(R.attr.uiAccent) else LessonPalette.of(i)
            val dot = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    marginEnd = dp(8f).toInt()
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(fill)
                    setStroke(
                        dp(if (i == selected) 3f else 1f).toInt(),
                        if (i == selected) attrColor(R.attr.uiText) else attrColor(R.attr.uiStroke)
                    )
                }
                setOnClickListener {
                    onPick(i)
                    buildColorRow(container, i, onPick)
                }
            }
            container.addView(dot)
        }
    }

    // ============================================================ Вкладка Импорт

    private fun bindImportPage() {
        cardFile = findViewById(R.id.card_file)
        txtFileName = findViewById(R.id.txt_file_name)
        spinnerSheet = findViewById(R.id.spinner_sheet)
        groupMode = findViewById(R.id.group_mode)
        gridConfig = findViewById(R.id.grid_config)
        rowsConfig = findViewById(R.id.rows_config)
        tableConfig = findViewById(R.id.table_config)
        spinnerDayRow = findViewById(R.id.spinner_day_row)
        spinnerTimeCol = findViewById(R.id.spinner_time_col)
        spinnerDayCol = findViewById(R.id.spinner_day_col)
        spinnerTimeRow = findViewById(R.id.spinner_time_row)
        txtPreview = findViewById(R.id.txt_preview)
        lblPreview = findViewById(R.id.lbl_preview)
        btnDetect = findViewById(R.id.btn_detect)
        txtResult = findViewById(R.id.txt_result)
        resultActions = findViewById(R.id.result_actions)

        findViewById<MaterialButton>(R.id.btn_pick_file).setOnClickListener {
            pickXlsx.launch(
                arrayOf(
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    "application/vnd.ms-excel",
                    "application/octet-stream",
                    "*/*"
                )
            )
        }

        spinnerSheet.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, position: Int, id: Long) {
                if (!suppressAuto && importSheets.isNotEmpty()) loadSheet(position)
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        groupMode.setOnCheckedChangeListener { _, _ -> updateModeVisibility(); recompute() }

        spinnerDayRow.onItemSelectedListener = simpleListener { recompute() }
        spinnerTimeCol.onItemSelectedListener = simpleListener { recompute() }
        spinnerDayCol.onItemSelectedListener = simpleListener { recompute() }
        spinnerTimeRow.onItemSelectedListener = simpleListener { recompute() }

        btnDetect.setOnClickListener { recompute() }
        findViewById<MaterialButton>(R.id.btn_add).setOnClickListener { applyImport(replace = false) }
        findViewById<MaterialButton>(R.id.btn_replace).setOnClickListener { applyImport(replace = true) }
    }

    private fun simpleListener(onChange: () -> Unit) = object : AdapterView.OnItemSelectedListener {
        override fun onItemSelected(p: AdapterView<*>?, v: View?, position: Int, id: Long) = onChange()
        override fun onNothingSelected(p: AdapterView<*>?) {}
    }

    private fun loadXlsx(uri: Uri) {
        try {
            val temp = File(cacheDir, "import.xlsx")
            contentResolver.openInputStream(uri)?.use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("Не удалось открыть файл")

            importFile = temp
            importSheets = runCatching { XlsxReader.sheetNames(temp) }.getOrDefault(emptyList())
                .ifEmpty { listOf("Лист 1") }

            txtFileName.text = uri.lastPathSegment?.substringAfterLast('/') ?: "файл.xlsx"
            cardFile.visibility = View.VISIBLE

            suppressAuto = true
            spinnerSheet.adapter = ArrayAdapter(
                this, android.R.layout.simple_spinner_dropdown_item, importSheets
            )
            spinnerSheet.setSelection(0)
            suppressAuto = false

            loadSheet(0)
        } catch (e: Exception) {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.import_xlsx)
                .setMessage("Ошибка чтения файла:\n${e.message}")
                .setPositiveButton(android.R.string.ok, null)
                .show()
        }
    }

    private fun loadSheet(index: Int) {
        val file = importFile ?: return
        try {
            val sheetName = importSheets.getOrNull(index)
            importRows = XlsxReader.readRows(file, sheetName)
        } catch (e: Exception) {
            importRows = emptyList()
            Toast.makeText(this, "Не удалось прочитать лист: ${e.message}", Toast.LENGTH_LONG).show()
        }
        buildPreviewTable()
        buildConfigControls()
        updateModeVisibility()
        recompute()
    }

    private fun buildPreviewTable() {
        lblPreview.visibility = View.VISIBLE
        txtPreview.visibility = View.VISIBLE
        btnDetect.visibility = View.VISIBLE

        val rows = importRows.take(15)
        if (rows.isEmpty()) {
            txtPreview.text = "(лист пуст)"
            return
        }
        val maxCols = rows.maxOf { it.size }.coerceAtMost(12)
        val header = StringBuilder("     ")
        for (c in 0 until maxCols) header.append(String.format("%-12s", colLetter(c)))
        header.append('\n')

        val body = rows.withIndex().joinToString("\n") { (index, row) ->
            val line = StringBuilder(String.format("%2d | ", index + 1))
            for (c in 0 until maxCols) {
                val cell = row.getOrNull(c).orEmpty().replace("\n", " ")
                line.append(String.format("%-12s", cell.take(11)))
            }
            line.toString()
        }
        txtPreview.text = header.toString() + body
    }

    private fun colLetter(index: Int): String {
        var i = index + 1
        val sb = StringBuilder()
        while (i > 0) {
            val r = (i - 1) % 26
            sb.insert(0, ('A' + r))
            i = (i - 1) / 26
        }
        return sb.toString()
    }

    private fun buildConfigControls() {
        val auto = XlsxScheduleMapper.detectConfig(importRows)

        // --- Сетка: строка с днями и столбец времени
        suppressAuto = true
        val rowLabels = importRows.indices.take(30).map { i ->
            val preview = importRows[i].filter { it.isNotBlank() }.take(4).joinToString(" | ").take(40)
            "Строка ${i + 1}: ${preview.ifBlank { "(пусто)" }}"
        }
        spinnerDayRow.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, rowLabels)
        spinnerDayRow.setSelection(auto.dayRow.coerceIn(0, maxOf(0, rowLabels.size - 1)))

        val colLabels = mutableListOf("— авто —")
        val headerRow = if (auto.mode == XlsxScheduleMapper.Mode.TABLE) auto.headerRow else auto.dayRow
        val maxCols = importRows.maxOfOrNull { it.size } ?: 0
        for (c in 0 until maxCols.coerceAtMost(20)) {
            val sample = importRows.getOrNull(maxOf(0, headerRow))?.getOrNull(c).orEmpty()
            colLabels.add("${colLetter(c)}: ${sample.take(18).ifBlank { "—" }}")
        }
        spinnerTimeCol.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, colLabels)
        spinnerTimeCol.setSelection(if (auto.timeCol >= 0) (auto.timeCol + 1).coerceIn(0, colLabels.size - 1) else 0)

        // --- Дни по строкам: столбец с днями и строка со временем
        val colLabelsNoAuto = mutableListOf<String>()
        for (c in 0 until maxCols.coerceAtMost(20)) {
            val sample = importRows.getOrNull(maxOf(0, headerRow))?.getOrNull(c).orEmpty()
            colLabelsNoAuto.add("${colLetter(c)}: ${sample.take(18).ifBlank { "—" }}")
        }
        spinnerDayCol.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, colLabelsNoAuto)
        spinnerDayCol.setSelection(auto.dayCol.coerceIn(0, maxOf(0, colLabelsNoAuto.size - 1)))
        spinnerTimeRow.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, rowLabels)
        spinnerTimeRow.setSelection(auto.timeRow.coerceIn(0, maxOf(0, rowLabels.size - 1)))

        // --- Таблица: колонки
        tableConfig.removeAllViews()
        columnSpinners.clear()
        val fields = listOf(
            "day" to R.string.col_day,
            "time" to R.string.col_time,
            "start" to R.string.col_start,
            "end" to R.string.col_end,
            "pair" to R.string.col_pair,
            "subject" to R.string.col_subject,
            "room" to R.string.col_room,
            "teacher" to R.string.col_teacher,
            "type" to R.string.col_type
        )
        val autoCols = auto.cols
        val autoMap = mapOf(
            "day" to autoCols.day, "time" to autoCols.time, "start" to autoCols.start,
            "end" to autoCols.end, "pair" to autoCols.pair, "subject" to autoCols.subject,
            "room" to autoCols.room, "teacher" to autoCols.teacher, "type" to autoCols.type
        )

        val colItems = mutableListOf(getString(R.string.none))
        for (c in 0 until maxCols.coerceAtMost(20)) {
            val sample = importRows.getOrNull(headerRow)?.getOrNull(c).orEmpty()
            colItems.add("${colLetter(c)}: ${sample.take(18).ifBlank { "—" }}")
        }

        for ((key, labelRes) in fields) {
            val label = TextView(this).apply {
                text = getString(labelRes)
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(0, dp(10f).toInt(), 0, dp(2f).toInt())
            }
            val spinner = Spinner(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(46f).toInt()
                )
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_chip_unchecked)
                setPadding(dp(12f).toInt(), 0, dp(12f).toInt(), 0)
                adapter = ArrayAdapter(
                    this@MainActivity, android.R.layout.simple_spinner_dropdown_item, colItems
                )
                val autoIndex = autoMap[key] ?: -1
                setSelection(if (autoIndex >= 0) (autoIndex + 1).coerceIn(0, colItems.size - 1) else 0)
                onItemSelectedListener = simpleListener { recompute() }
            }
            columnSpinners[key] = spinner
            tableConfig.addView(label)
            tableConfig.addView(spinner)
        }
        suppressAuto = false
        recompute()
    }

    private fun updateModeVisibility() {
        when (groupMode.checkedRadioButtonId) {
            R.id.radio_grid -> {
                gridConfig.visibility = View.VISIBLE
                rowsConfig.visibility = View.GONE
                tableConfig.visibility = View.GONE
            }
            R.id.radio_rows -> {
                gridConfig.visibility = View.GONE
                rowsConfig.visibility = View.VISIBLE
                tableConfig.visibility = View.GONE
            }
            R.id.radio_table -> {
                gridConfig.visibility = View.GONE
                rowsConfig.visibility = View.GONE
                tableConfig.visibility = View.VISIBLE
            }
            else -> {
                gridConfig.visibility = View.GONE
                rowsConfig.visibility = View.GONE
                tableConfig.visibility = View.GONE
            }
        }
    }

    private fun currentConfig(): XlsxScheduleMapper.ImportConfig {
        val auto = XlsxScheduleMapper.detectConfig(importRows)
        return when (groupMode.checkedRadioButtonId) {
            R.id.radio_grid -> XlsxScheduleMapper.ImportConfig(
                mode = XlsxScheduleMapper.Mode.GRID,
                dayRow = spinnerDayRow.selectedItemPosition,
                timeCol = spinnerTimeCol.selectedItemPosition - 1
            )
            R.id.radio_rows -> XlsxScheduleMapper.ImportConfig(
                mode = XlsxScheduleMapper.Mode.ROWS,
                dayCol = spinnerDayCol.selectedItemPosition,
                timeRow = spinnerTimeRow.selectedItemPosition
            )
            R.id.radio_table -> XlsxScheduleMapper.ImportConfig(
                mode = XlsxScheduleMapper.Mode.TABLE,
                headerRow = if (auto.headerRow >= 0) auto.headerRow else 0,
                cols = XlsxScheduleMapper.Cols(
                    day = columnIndex("day"),
                    time = columnIndex("time"),
                    start = columnIndex("start"),
                    end = columnIndex("end"),
                    pair = columnIndex("pair"),
                    subject = columnIndex("subject"),
                    room = columnIndex("room"),
                    teacher = columnIndex("teacher"),
                    type = columnIndex("type")
                )
            )
            else -> auto
        }
    }

    private fun columnIndex(key: String): Int? {
        val pos = columnSpinners[key]?.selectedItemPosition ?: 0
        return if (pos <= 0) null else pos - 1
    }

    private fun recompute() {
        if (importRows.isEmpty() || suppressAuto) return
        lastLessons = XlsxScheduleMapper.toLessons(importRows, currentConfig(), selectedDay)
        txtResult.visibility = View.VISIBLE

        if (lastLessons.isEmpty()) {
            txtResult.text = getString(R.string.import_nothing_found)
            txtResult.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            resultActions.visibility = View.GONE
            return
        }

        txtResult.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
        txtResult.text = buildImportSummary(lastLessons)
        resultActions.visibility = View.VISIBLE
    }

    private fun buildImportSummary(lessons: List<Lesson>): String {
        val sb = StringBuilder()
        sb.append(getString(R.string.recognized, lessons.size)).append("\n")
        val weeks = lessons.map { it.week }.distinct().sorted()
        for (week in weeks) {
            val weekLessons = lessons.filter { it.week == week }
            val header = when (week) {
                1 -> "1 неделя"
                2 -> "2 неделя"
                else -> "Каждую неделю"
            }
            sb.append("\n").append(header).append(" — ").append(weekLessons.size).append('\n')
            for (day in 1..7) {
                val list = weekLessons.filter { it.day == day }.sortedBy { it.startMin }
                if (list.isEmpty()) continue
                sb.append("  ").append(TimeUtils.dayName(day)).append(" — ").append(list.size).append('\n')
                list.take(5).forEach { l ->
                    sb.append("     ").append(l.start).append("–").append(l.end).append("  ")
                    if (l.group.isNotBlank()) sb.append(l.group).append(": ")
                    sb.append(l.subject)
                    if (l.room.isNotBlank()) sb.append(" · ").append(l.room)
                    sb.append('\n')
                }
                if (list.size > 5) sb.append("     …\n")
            }
        }
        return sb.toString().trim()
    }

    private fun applyImport(replace: Boolean) {
        if (lastLessons.isEmpty()) return
        XlsxScheduleMapper.findWeekAnchor(importRows)?.let { ScheduleRepository.setAnchor(this, it) }
        if (replace) ScheduleRepository.clear(this)
        val count = ScheduleRepository.addAll(this, lastLessons)
        selectedDay = if (lastLessons.any { it.day == TimeUtils.todayIsoDay() }) {
            TimeUtils.todayIsoDay()
        } else lastLessons.first().day
        buildDayChips()
        refresh()
        updateWidget()
        Toast.makeText(this, getString(R.string.import_done, count), Toast.LENGTH_SHORT).show()
        bottomNav.selectedItemId = R.id.nav_schedule
    }

    // ============================================================ Импорт текстом

    private fun showImportTextDialog() {
        val view = layoutInflater.inflate(R.layout.dialog_import, null)
        val input = view.findViewById<TextInputEditText>(R.id.import_text)

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.import_text)
            .setView(view)
            .setPositiveButton(R.string.save) { _, _ ->
                val text = input.text?.toString().orEmpty()
                val parsed = ScheduleParser.parse(text, selectedDay)
                if (parsed.isEmpty()) {
                    Toast.makeText(this, R.string.import_nothing, Toast.LENGTH_LONG).show()
                } else {
                    val count = ScheduleRepository.addAll(this, parsed)
                    selectedDay = parsed.first().day
                    buildDayChips()
                    refresh()
                    updateWidget()
                    Toast.makeText(this, getString(R.string.import_done, count), Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
