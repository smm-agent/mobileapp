package op.assistant

/**
 * The words of the assistant that are not the agent's (those come with its status: title, hint, placeholder, and the
 * server's own answers to a session). Russian and English, as the rest of the app; the language is the host's
 * (`runtime.locale.langTag`), anything but Russian reads English.
 */
internal class AssistantWords(lang: String) {
    private val ru = lang.startsWith("ru")
    private fun t(ru: String, en: String) = if (this.ru) ru else en

    val title = t("Ассистент", "Assistant")
    val conversations = t("Диалоги", "Conversations")
    val newConversation = t("Новый диалог", "New conversation")
    val untitled = t("Без названия", "Untitled")
    val active = t("Текущий", "Current")
    val delete = t("Удалить", "Delete")
    val send = t("Отправить", "Send")
    val stop = t("Стоп", "Stop")
    val placeholder = t("Спросите ассистента…", "Ask the assistant…")
    val welcome = t("Чем помочь?", "How can I help?")
    val thinking = t("Думает…", "Thinking…")
    val reasoning = t("Размышления", "Reasoning")
    val tool = t("Инструмент", "Tool")
    val running = t("выполняется", "running")
    val failed = t("ошибка", "failed")
    val input = t("Параметры", "Input")
    val output = t("Результат", "Result")
    val retry = t("Повторить", "Retry")
    val close = t("Закрыть", "Close")
    val back = t("Назад", "Back")
    val share = t("Поделиться", "Share")
    val loading = t("Загрузка…", "Loading…")
    val notConnected = t("Ассистент не подключён", "The assistant is not connected")
    val noConversations = t("Диалогов пока нет", "No conversations yet")
    val history = t("История разговоров", "Conversation history")
    val conversationsOverline = t("ДИАЛОГИ", "CONVERSATIONS")
    val disclaimer = t(
        "Ассистент может ошибаться. Одобрять и отклонять публикации он не умеет — это решаете вы.",
        "The assistant can be wrong. It cannot approve or reject posts — that is for you to decide.",
    )
    val failedTitle = t("Не получилось", "Something went wrong")
    val notConnectedHint = t(
        "Проверьте связь с сервером и попробуйте ещё раз",
        "Check the connection to the server and try again",
    )
    val noConversationsHint = t("Начните новый — он появится здесь", "Start a new one — it will show here")
    val done = t("готово", "done")
    fun tokens(n: Long) = t("токенов: $n", "tokens: $n")

    /** The device's token is gone (401 of the session call): the app already shows «Нужен вход» for the connection. */
    val signedOut = t("Сессия истекла — войдите в это подключение заново", "The session has expired — sign in to this connection again")

    /** 403 with no words of the server's own: the account is not in the group that carries the assistant. */
    val notAvailable = t(
        "Ассистент вам не выдан. Попросите администратора добавить вас в группу «OpenPost users».",
        "The assistant is not enabled for you. Ask an administrator to add you to the «OpenPost users» group.",
    )

    /** 503 with no words of the server's own. */
    val off = t(
        "На этом сервере ассистент выключен — его включает администратор.",
        "The assistant is switched off on this server — an administrator turns it on.",
    )

    /** 404 of the session call: a server that predates the app's assistant. */
    val serverTooOld = t(
        "Сервер старше этого приложения: ассистенту нужно обновление сервера.",
        "The server is older than this app: the assistant needs a server update.",
    )

    /** The connection the chat was opened for is not in the app any more. */
    val noConnection = t("Нет подключения к серверу", "No connection to a server")
    val noConnectionHint = t("Добавьте сервер в «Мои подключения».", "Add a server in «My connections».")
}
