package io.github.deskstride

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields

/** Activities: totals for today/week/month/year, today's walks and a month calendar archive. */
class HistoryActivity : AppCompatActivity() {

    private val store by lazy { SessionStore(this) }
    private var all: List<StoredSession> = emptyList()
    private var byDay: Map<LocalDate, List<StoredSession>> = emptyMap()
    private var month = YearMonth.now()
    private var selected: LocalDate? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)
        findViewById<View>(R.id.btnBack).onTap { finish() }
        findViewById<View>(R.id.btnPrevMonth).onTap { month = month.minusMonths(1); renderCalendar() }
        findViewById<View>(R.id.btnNextMonth).onTap { month = month.plusMonths(1); renderCalendar() }
    }

    override fun onResume() {
        super.onResume()
        render() // refresh after a delete or a send from the report
    }

    private fun render() {
        all = store.all()
        byDay = all.groupBy { ActivityStats.date(it.session.startMs) }
        val sessions = all.map { it.session }
        val today = LocalDate.now()
        fun period(id: Int, label: Int, from: LocalDate) {
            val t = ActivityStats.totals(ActivityStats.between(sessions, from, today))
            val card = findViewById<View>(id)
            card.findViewById<TextView>(R.id.label).setText(label)
            card.findViewById<TextView>(R.id.value).text = Fmt.km(t.distanceM)
            card.findViewById<TextView>(R.id.sub).text = summary(t)
        }
        period(R.id.perToday, R.string.period_today, today)
        period(R.id.perWeek, R.string.period_week, ActivityStats.weekStart(today, Fmt.locale))
        period(R.id.perMonth, R.string.period_month, today.withDayOfMonth(1))
        period(R.id.perYear, R.string.period_year, today.withDayOfYear(1))

        val todays = byDay[today].orEmpty()
        findViewById<View>(R.id.todayEmpty).visibility = if (todays.isEmpty()) View.VISIBLE else View.GONE
        fillList(findViewById(R.id.todayList), todays)
        renderCalendar()
    }

    private fun summary(t: Totals) = getString(R.string.steps_count, Fmt.int(t.steps)) + " · " + hours(t.durationS)

    private fun hours(s: Long) =
        if (s >= 3600) String.format(Fmt.locale, "%dh %02dm", s / 3600, s / 60 % 60) else "${s / 60}m"

    private fun renderCalendar() {
        findViewById<TextView>(R.id.monthTitle).text =
            month.format(DateTimeFormatter.ofPattern("LLLL yyyy", Fmt.locale)).replaceFirstChar { it.uppercase() }
        findViewById<View>(R.id.btnNextMonth).isEnabled = month < YearMonth.now()
        findViewById<View>(R.id.btnNextMonth).alpha = if (month < YearMonth.now()) 1f else 0.35f

        val grid = findViewById<GridLayout>(R.id.calendar)
        grid.removeAllViews()
        val dp = resources.displayMetrics.density
        fun cell(text: String) = TextView(this).apply {
            this.text = text
            gravity = Gravity.CENTER
            textSize = 14f
            layoutParams = GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED),
                GridLayout.spec(GridLayout.UNDEFINED, GridLayout.CENTER, 1f),
            ).apply { width = (38 * dp).toInt(); height = (38 * dp).toInt(); setMargins(0, (2 * dp).toInt(), 0, (2 * dp).toInt()) }
            grid.addView(this)
        }
        // weekday initials, starting on the locale's first day of the week
        val first = WeekFields.of(Fmt.locale).firstDayOfWeek
        repeat(7) { i ->
            cell(first.plus(i.toLong()).getDisplayName(TextStyle.NARROW, Fmt.locale)).setTextColor(color(R.color.text_dim))
        }
        val today = LocalDate.now()
        for (d in ActivityStats.monthCells(month, Fmt.locale)) {
            if (d == null) { cell(""); continue }
            val walked = byDay.containsKey(d)
            cell(d.dayOfMonth.toString()).apply {
                setTextColor(color(when { d == selected -> R.color.on_accent; d == today -> R.color.accent; else -> R.color.text }))
                if (d == today) setTypeface(typeface, Typeface.BOLD)
                if (walked || d == selected) {
                    setBackgroundResource(R.drawable.bg_pill)
                    backgroundTintList = ColorStateList.valueOf(
                        if (d == selected) color(R.color.accent) else 0x4000D69A, // walked: translucent accent
                    )
                }
                if (!d.isAfter(today)) onTap { selected = d; renderCalendar() }
            }
        }

        val inMonth = ActivityStats.between(all.map { it.session }, month.atDay(1), month.atEndOfMonth())
        findViewById<TextView>(R.id.monthSummary).text =
            if (inMonth.isEmpty()) "" else "${Fmt.km(inMonth.sumOf { it.distanceM })} km · " + summary(ActivityStats.totals(inMonth))

        val sel = selected
        val dayTitle = findViewById<TextView>(R.id.dayTitle)
        val dayList = findViewById<LinearLayout>(R.id.dayList)
        if (sel == null) { dayTitle.visibility = View.GONE; dayList.removeAllViews(); return }
        dayTitle.visibility = View.VISIBLE
        dayTitle.text = Fmt.day(sel.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli())
        val list = byDay[sel].orEmpty()
        findViewById<View>(R.id.dayEmpty).visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        fillList(dayList, list)
    }

    private fun fillList(list: LinearLayout, items: List<StoredSession>) {
        list.removeAllViews()
        val inflater = LayoutInflater.from(this)
        for (st in items) {
            val s = st.session
            val row = inflater.inflate(R.layout.item_session, list, false)
            row.findViewById<TextView>(R.id.title).text =
                Fmt.time(s.startMs)
            row.findViewById<TextView>(R.id.subtitle).text =
                "${Fmt.duration(s.durationS)} · ${Fmt.km(s.distanceM)} km · " + getString(R.string.steps_count, Fmt.int(s.steps))
            val c = when (st.hc) {
                HcStatus.Sent -> R.color.accent
                is HcStatus.Failed -> R.color.error
                HcStatus.Pending -> R.color.warn
            }
            row.findViewById<View>(R.id.hcDot).backgroundTintList = ColorStateList.valueOf(color(c))
            row.onTap { startActivity(ReportActivity.intent(this, st.id)) }
            list.addView(row)
        }
    }

    private fun color(id: Int) = ContextCompat.getColor(this, id)
}
