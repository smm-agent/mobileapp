package op.ui.kit

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import op.i18n.I18n
import op.i18n.tr

/**
 * A platform as the server names it (`Account.socialNetwork`): its title, its own colour — the only colour literal
 * a screen may show besides the theme's — and a two-letter glyph for the round mark.
 */
data class NetInfo(val id: String, private val ru: String, val color: Color, val glyph: String, private val en: String = ru) {
    val title: String get() = if (I18n.en) en else ru
}

object Nets {
    private val known = listOf(
        NetInfo("telegram", "Telegram", Color(0xFF2AABEE), "tg"),
        NetInfo("vk", "ВКонтакте", Color(0xFF2D6BE4), "vk", "VK"),
        NetInfo("ok", "Одноклассники", Color(0xFFEE8208), "ok", "OK"),
        NetInfo("max", "MAX", Color(0xFF6E4BF5), "mx"),
        NetInfo("youtube", "YouTube", Color(0xFFE62117), "yt"),
        NetInfo("rutube", "Rutube", Color(0xFF0C1A2B), "rt"),
        NetInfo("dzen", "Дзен", Color(0xFF1F1F1F), "dz", "Dzen"),
        NetInfo("instagram", "Instagram", Color(0xFFC13584), "ig"),
        NetInfo("tiktok", "TikTok", Color(0xFF111111), "tt"),
        NetInfo("twogis", "2ГИС", Color(0xFF19AA1E), "2g", "2GIS"),
        NetInfo("yandex_maps", "Яндекс Карты", Color(0xFFD93A26), "ym", "Yandex Maps"),
        NetInfo("google_business", "Google Бизнес", Color(0xFF4285F4), "gb", "Google Business"),
        NetInfo("vc", "vc.ru", Color(0xFFE8417C), "vc"),
        NetInfo("pikabu", "Пикабу", Color(0xFF8AC858), "pk", "Pikabu"),
        NetInfo("teletype", "Teletype", Color(0xFF3C3C3C), "tl"),
        NetInfo("website", "Сайт", Color(0xFF475569), "ww", "Website"),
        NetInfo("twitter", "X", Color(0xFF0F1419), "x"),
        NetInfo("facebook", "Facebook", Color(0xFF1877F2), "fb"),
        NetInfo("threads", "Threads", Color(0xFF101010), "th"),
        NetInfo("linkedin", "LinkedIn", Color(0xFF0A66C2), "in"),
        NetInfo("reddit", "Reddit", Color(0xFFFF4500), "rd"),
        NetInfo("medium", "Medium", Color(0xFF121212), "md"),
        NetInfo("pinterest", "Pinterest", Color(0xFFE60023), "pi"),
        NetInfo("github", "GitHub", Color(0xFF24292F), "gh"),
        NetInfo("discord", "Discord", Color(0xFF5865F2), "dc"),
        NetInfo("tenchat", "TenChat", Color(0xFFE4312B), "tc"),
    )
    /** Площадки из приложения (с русскими названиями) главнее, остальные берутся из каталога сайта — [SITE_NETS]. */
    private val byId = SITE_NETS.associateBy { it.id } + known.associateBy { it.id }

    fun of(id: String?): NetInfo = byId[id ?: ""] ?: NetInfo(id.orEmpty(), id.orEmpty().replace('_', ' ').replaceFirstChar { it.uppercase() }, Color(0xFF64748B), id.orEmpty().take(2))
}

/** Variant statuses of the server: `draft | generating | pending_review | changes_requested | approved | rejected | publishing | scheduled | published | failed | cancelled`. */
object VariantStatus {
    fun label(s: String): String = when (s) {
        "draft" -> tr("Черновик")
        "generating" -> tr("Готовится")
        "pending_review" -> tr("На согласовании")
        "changes_requested" -> tr("На доработке")
        "approved" -> tr("Утверждено")
        "rejected" -> tr("Отклонено")
        "publishing" -> tr("Публикуется")
        "scheduled" -> tr("Запланировано")
        "published" -> tr("Опубликовано")
        "failed" -> tr("Ошибка")
        "cancelled" -> tr("Отменено")
        else -> s
    }

    fun tone(s: String): Tone = when (s) {
        "pending_review" -> Tone.Warn
        "changes_requested", "failed" -> Tone.Danger
        "approved", "published" -> Tone.Success
        "scheduled", "publishing", "generating" -> Tone.Running
        "rejected", "cancelled" -> Tone.Muted
        else -> Tone.Neutral
    }
}

/** Formats: `post | short | video | story | video_note | article | link | thread`. */
fun formatLabel(f: String): String = when (f) {
    "post" -> tr("Пост")
    "short" -> tr("Шортс")
    "video" -> tr("Видео")
    "story" -> tr("Сторис")
    "video_note" -> tr("Кружок")
    "article" -> tr("Статья")
    "link" -> tr("Ссылка")
    "thread" -> tr("Цепочка")
    else -> f
}

/** Task statuses: `pending | claimed | done | failed | cancelled` (+ needs help when a question is open). */
object TaskStatus {
    fun label(s: String, asking: Boolean = false): String = when {
        asking -> tr("Нужна помощь")
        s == "pending" -> tr("В очереди")
        s == "claimed" -> tr("В работе")
        s == "done" -> tr("Готово")
        s == "failed" -> tr("Ошибка")
        s == "cancelled" -> tr("Отменено")
        else -> s
    }

    fun tone(s: String, asking: Boolean = false): Tone = when {
        asking -> Tone.Warn
        s == "claimed" -> Tone.Running
        s == "done" -> Tone.Success
        s == "failed" -> Tone.Danger
        s == "cancelled" -> Tone.Muted
        else -> Tone.Neutral
    }
}

/** The colour of a connection's label, by its key (`OpConnection.color`). */
fun connColor(key: String): Color = when (key) {
    "blue" -> Color(0xFF2563EB)
    "green" -> Color(0xFF16A34A)
    "violet" -> Color(0xFF7C3AED)
    "amber" -> Color(0xFFD97706)
    "rose" -> Color(0xFFE11D48)
    "teal" -> Color(0xFF0D9488)
    else -> Color(0xFF475569)
}

/** «2 ч», «3 дн», «5 мин» from an ISO instant to now. */
fun ago(iso: String?, nowMs: Long): String {
    val t = iso?.let { parseIsoMs(it) } ?: return ""
    val m = ((nowMs - t) / 60_000).coerceAtLeast(0)
    return when {
        m < 1 -> tr("сейчас")
        m < 60 -> tr("{0} мин", m)
        m < 60 * 24 -> tr("{0} ч", m / 60)
        else -> tr("{0} дн", m / 60 / 24)
    }
}

/** Milliseconds since the epoch of `2026-12-05T10:20:30.123Z` (or with an offset); null if it is not one. */
fun parseIsoMs(iso: String): Long? = runCatching { kotlin.time.Instant.parse(iso).toEpochMilliseconds() }.getOrNull()

@Composable
fun netColor(id: String?): Color = Nets.of(id).color
