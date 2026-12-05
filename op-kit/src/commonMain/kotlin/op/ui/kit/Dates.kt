package op.ui.kit

import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import op.i18n.I18n
import op.i18n.tr

/** Dates of the server (ISO instants) in the device's time zone, the way the screens say them. */
object Dates {
    var zone: TimeZone = TimeZone.currentSystemDefault()

    fun local(iso: String?): LocalDateTime? = iso?.let { runCatching { Instant.parse(it).toLocalDateTime(zone) }.getOrNull() }

    fun today(): LocalDate = Clock.System.now().toLocalDateTime(zone).date

    fun clock(t: LocalDateTime): String = t.hour.toString().padStart(2, '0') + ":" + t.minute.toString().padStart(2, '0')

    private val monthsRu = listOf("янв", "фев", "мар", "апр", "мая", "июн", "июл", "авг", "сен", "окт", "ноя", "дек")
    private val monthsEn = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private val daysRu = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
    private val daysEn = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    private val daysFullRu = listOf("понедельник", "вторник", "среда", "четверг", "пятница", "суббота", "воскресенье")
    private val daysFullEn = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

    fun weekdayShort(d: LocalDate): String = (if (I18n.en) daysEn else daysRu)[d.dayOfWeek.ordinal]
    fun weekdayFull(d: LocalDate): String = (if (I18n.en) daysFullEn else daysFullRu)[d.dayOfWeek.ordinal]
    fun short(d: LocalDate): String = if (I18n.en) "${monthsEn[d.month.ordinal]} ${d.day}" else "${d.day} ${monthsRu[d.month.ordinal]}"

    /** «Сегодня», «Завтра», «Вчера», else «Пт, 6 дек». */
    fun dayName(d: LocalDate): String {
        val t = today()
        return when (d) {
            t -> tr("Сегодня")
            LocalDate.fromEpochDays(t.toEpochDays() + 1) -> tr("Завтра")
            LocalDate.fromEpochDays(t.toEpochDays() - 1) -> tr("Вчера")
            else -> weekdayShort(d) + ", " + short(d)
        }
    }
}

/** «Сегодня, 18:00», «Пт, 6 дек, 10:00»; «Без даты» for none. */
fun whenText(iso: String?): String {
    val t = Dates.local(iso) ?: return tr("Без даты")
    return Dates.dayName(t.date) + ", " + Dates.clock(t)
}
