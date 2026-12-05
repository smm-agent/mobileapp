package op.i18n

/**
 * Two languages: Russian (the source, the key of every text) and English. Chosen once at start — `?lang=en` on
 * the web — and kept for the session, so a screenshot names its language in its address.
 */
object I18n {
    var lang: String = "ru"
    val en: Boolean get() = lang == "en"
}

/** The text in the language in force; the Russian source is the key and the fallback. */
fun tr(s: String): String = if (I18n.en) En[s] ?: s else s

/** The same with `{0}`, `{1}` … filled in: a translation may put them in another order. */
fun tr(s: String, vararg args: Any?): String {
    var t = tr(s)
    args.forEachIndexed { i, a -> t = t.replace("{$i}", a.toString()) }
    return t
}

/** A count with the noun that fits it: `plural(3, "пост", "поста", "постов", "post", "posts")`. */
fun plural(n: Int, one: String, few: String, many: String, enOne: String, enMany: String): String {
    if (I18n.en) return "$n " + if (n == 1) enOne else enMany
    val m10 = n % 10
    val m100 = n % 100
    val w = when {
        m10 == 1 && m100 != 11 -> one
        m10 in 2..4 && m100 !in 12..14 -> few
        else -> many
    }
    return "$n $w"
}
