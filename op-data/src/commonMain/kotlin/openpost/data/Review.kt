package openpost.data

/** The GraphQL of review: the queue, a publication with its variants and revisions. */
public object Gq {
    public const val MEDIA: String = "id projectId variantId name kind source mimeType size status url previewUrl createdAt av { durationSec width height }"
    public const val ACCOUNT: String = "id name socialNetwork category url publishMode formats language"
    public const val REVISION: String = "id variantId number content title mediaIds authorType note createdAt media { $MEDIA }"
    public const val VARIANT: String =
        "id publicationId publication { id name projectId } accountId account { $ACCOUNT } status content mediaIds media { $MEDIA } " +
            "scheduledAt effectiveScheduledAt currentRevisionId currentRevisionNumber approvedRevisionId approvedAt externalUrl screenshotUrl " +
            "publishedAt platformScheduledAt publishMode format errorReason needsHuman openTaskId waitingSince"
    public const val EVENT: String = "id variantId revisionId action fromStatus toStatus comment actorType userId workerId taskId createdAt"
    public const val PUBLICATION: String = "id projectId name topicId topic { id name color } scheduledAt rollup"
}

public suspend fun OpClient.reviewQueue(conn: String, project: String): Result<ReviewQueue> = query(
    conn,
    "query(\$p: ID!) { reviewQueue(projectId: \$p) { total groups { publication { ${Gq.PUBLICATION} } variants { ${Gq.VARIANT} } } } }",
    "reviewQueue", ReviewQueue.serializer(), vars("p" to project),
)

public suspend fun OpClient.publication(conn: String, id: String): Result<Publication> = query(
    conn,
    "query(\$id: ID!) { publication(id: \$id) { ${Gq.PUBLICATION} variants { ${Gq.VARIANT} revisions { ${Gq.REVISION} } events { ${Gq.EVENT} } } } }",
    "publication", Publication.serializer(), vars("id" to id),
)

public suspend fun OpClient.variant(conn: String, id: String): Result<Variant> = query(
    conn,
    "query(\$id: ID!) { variant(id: \$id) { ${Gq.VARIANT} revisions { ${Gq.REVISION} } } }",
    "variant", Variant.serializer(), vars("id" to id),
)


/** «Утвердить»: only the revision the person saw — a newer one makes the server refuse (CONFLICT). */
public suspend fun OpClient.approve(conn: String, variantId: String, expectedRevisionId: String, comment: String? = null): Result<Variant> = query(
    conn,
    "mutation(\$v: ID!, \$r: ID!, \$c: String) { approveVariant(variantId: \$v, expectedRevisionId: \$r, comment: \$c) { ${Gq.VARIANT} } }",
    "approveVariant", Variant.serializer(), vars("v" to variantId, "r" to expectedRevisionId, "c" to comment),
)

/** [allPlatforms]: the shared edits also go to the other platforms with the same video; by default only this variant. */
public suspend fun OpClient.requestChanges(conn: String, variantId: String, comment: String, allPlatforms: Boolean = false): Result<Variant> = query(
    conn,
    "mutation(\$v: ID!, \$c: String, \$a: Boolean) { requestChanges(variantId: \$v, comment: \$c, allPlatforms: \$a) { ${Gq.VARIANT} } }",
    "requestChanges", Variant.serializer(), vars("v" to variantId, "c" to comment, "a" to allPlatforms),
)

/** «Отправить правки» for several variants at once (the task list): each one's open edits become its revise task. */
public suspend fun OpClient.sendEdits(conn: String, variantIds: List<String>, comment: String? = null, allPlatforms: Boolean = false): Result<Unit> = run(
    conn,
    "mutation(\$v: [ID!]!, \$c: String, \$a: Boolean) { sendEdits(variantIds: \$v, comment: \$c, allPlatforms: \$a) { id } }",
    vars("v" to variantIds, "c" to comment, "a" to allPlatforms),
)

/** Cancels the unsent edits of these variants: new ones are deleted, reopened ones return to the agent's answer. */
public suspend fun OpClient.discardEdits(conn: String, variantIds: List<String>): Result<Unit> = run(
    conn,
    "mutation(\$v: [ID!]!) { discardEdits(variantIds: \$v) }",
    vars("v" to variantIds),
)

/** Variants of the project waiting for review with edits placed but not sent yet. */
public suspend fun OpClient.unsentEdits(conn: String, project: String): Result<List<UnsentEdits>> = query(
    conn,
    "query(\$p: ID!) { unsentEdits(projectId: \$p) { variantId publicationId publicationName accountName socialNetwork count } }",
    "unsentEdits", kotlinx.serialization.builtins.ListSerializer(UnsentEdits.serializer()), vars("p" to project),
)

public suspend fun OpClient.reject(conn: String, variantId: String, comment: String? = null, redo: Boolean = false): Result<Variant> = query(
    conn,
    "mutation(\$v: ID!, \$c: String, \$r: Boolean) { rejectVariant(variantId: \$v, comment: \$c, redo: \$r) { ${Gq.VARIANT} } }",
    "rejectVariant", Variant.serializer(), vars("v" to variantId, "c" to comment, "r" to redo),
)

/** Edits of a variant: [open] not handled by the agent yet, of them [unsent] not handed to it at all. */
public data class NoteCounts(val open: Int, val unsent: Int)

public suspend fun OpClient.noteCounts(conn: String, variantId: String): Result<NoteCounts> = query(
    conn,
    "query(\$v: ID!) { videoNotes(variantId: \$v) { status sentAt } }",
    "videoNotes", kotlinx.serialization.builtins.ListSerializer(NoteStatus.serializer()), vars("v" to variantId),
).map { list -> NoteCounts(list.count { it.status == "open" }, list.count { it.status == "open" && it.sentAt == null }) }

/** How many edits (video notes, marks) of the variant are still open: not handled by the agent yet. */
public suspend fun OpClient.openNoteCount(conn: String, variantId: String): Result<Int> = noteCounts(conn, variantId).map { it.open }

/** «Отменить площадку»: the variant is taken off (its tasks stop, a scheduled post is unscheduled); the platform can be added again. */
public suspend fun OpClient.cancelVariant(conn: String, variantId: String, comment: String? = null): Result<Variant> = query(
    conn,
    "mutation(\$v: ID!, \$c: String) { cancelVariant(variantId: \$v, comment: \$c) { ${Gq.VARIANT} } }",
    "cancelVariant", Variant.serializer(), vars("v" to variantId, "c" to comment),
)

public suspend fun OpClient.revokeApproval(conn: String, variantId: String, comment: String? = null): Result<Variant> = query(
    conn,
    "mutation(\$v: ID!, \$c: String) { revokeApproval(variantId: \$v, comment: \$c) { ${Gq.VARIANT} } }",
    "revokeApproval", Variant.serializer(), vars("v" to variantId, "c" to comment),
)

public suspend fun OpClient.submit(conn: String, variantId: String): Result<Variant> = query(
    conn,
    "mutation(\$v: ID!) { submitVariant(variantId: \$v) { ${Gq.VARIANT} } }",
    "submitVariant", Variant.serializer(), vars("v" to variantId),
)

/**
 * A new version with this text. The server takes a version as given: what is not passed is not in it, so the
 * files and the title of the version being edited go along.
 */
public suspend fun OpClient.saveRevision(conn: String, variantId: String, content: String, mediaIds: List<String>, title: String? = null, note: String? = null): Result<SaveRevisionResult> = query(
    conn,
    "mutation(\$v: ID!, \$t: String!, \$h: String, \$m: [ID!], \$n: String) { saveVariantRevision(variantId: \$v, content: \$t, title: \$h, mediaIds: \$m, note: \$n) { revision { ${Gq.REVISION} } variant { ${Gq.VARIANT} } } }",
    "saveVariantRevision", SaveRevisionResult.serializer(), vars("v" to variantId, "t" to content, "h" to title, "m" to mediaIds, "n" to note),
)

/**
 * «+ Площадка»: another platform for the publication — a new variant, approved on its own. [content] and
 * [mediaIds] are what the new variant starts with (a copy of the open one, or empty).
 */
public suspend fun OpClient.addVariant(
    conn: String,
    publicationId: String,
    accountId: String,
    content: String,
    title: String?,
    mediaIds: List<String>,
    submit: Boolean,
    format: String,
): Result<Variant> = query(
    conn,
    "mutation(\$p: ID!, \$a: ID!, \$c: String!, \$t: String, \$m: [ID!], \$s: Boolean, \$f: String) { addVariant(publicationId: \$p, accountId: \$a, content: \$c, title: \$t, mediaIds: \$m, submit: \$s, format: \$f) { ${Gq.VARIANT} } }",
    "addVariant", Variant.serializer(), vars("p" to publicationId, "a" to accountId, "c" to content, "t" to title, "m" to mediaIds, "s" to submit, "f" to format),
)

/** What a new platform would carry over from the publication's other platforms (nothing is created). */
public suspend fun OpClient.adaptPlan(conn: String, publicationId: String, accountId: String, format: String): Result<AdaptPlan> = query(
    conn,
    "query(\$p: ID!, \$a: ID!, \$f: String) { adaptPlan(publicationId: \$p, accountId: \$a, format: \$f) { language source { variantId name language status format approved } items { key kind title detail from fromLanguage translate include reason } } }",
    "adaptPlan", AdaptPlan.serializer(), vars("p" to publicationId, "a" to accountId, "f" to format),
)

/**
 * «+ Площадка» with the agent's rework: a new variant from the closest approved one, and a task with the language,
 * frame, note and the edits / chunks left on ([include] turns a skipped item on, [exclude] turns an included one off).
 */
public suspend fun OpClient.adaptVariant(
    conn: String,
    publicationId: String,
    accountId: String,
    format: String,
    translate: Boolean,
    frame: String?,
    note: String?,
    include: List<String>,
    exclude: List<String>,
): Result<AdaptResult> = query(
    conn,
    "mutation(\$p: ID!, \$a: ID!, \$f: String, \$t: Boolean, \$fr: String, \$n: String, \$i: [String!], \$e: [String!]) { adaptVariant(publicationId: \$p, accountId: \$a, format: \$f, translate: \$t, frame: \$fr, note: \$n, include: \$i, exclude: \$e) { taskId variant { ${Gq.VARIANT} } } }",
    "adaptVariant", AdaptResult.serializer(), vars("p" to publicationId, "a" to accountId, "f" to format, "t" to translate, "fr" to frame, "n" to note, "i" to include, "e" to exclude),
)

public suspend fun OpClient.comment(conn: String, variantId: String, text: String): Result<ReviewEvent> = query(
    conn,
    "mutation(\$v: ID!, \$c: String!) { addVariantComment(variantId: \$v, comment: \$c) { ${Gq.EVENT} } }",
    "addVariantComment", ReviewEvent.serializer(), vars("v" to variantId, "c" to text),
)

public suspend fun OpClient.setSchedule(conn: String, variantId: String, at: String?): Result<Variant> = query(
    conn,
    "mutation(\$v: ID!, \$a: String) { setVariantSchedule(variantId: \$v, scheduledAt: \$a) { ${Gq.VARIANT} } }",
    "setVariantSchedule", Variant.serializer(), vars("v" to variantId, "a" to at),
)

public suspend fun OpClient.retryPublish(conn: String, variantId: String): Result<Variant> = query(
    conn,
    "mutation(\$v: ID!) { retryPublish(variantId: \$v) { ${Gq.VARIANT} } }",
    "retryPublish", Variant.serializer(), vars("v" to variantId),
)

/** The variant as the editors need it: the revisions' media with their frames and sound, and the agent's edit data ([Revision.edit]). */
public suspend fun OpClient.variantForEditing(conn: String, id: String): Result<Variant> {
    val media = "${Gq.MEDIA.replace("av { durationSec width height }", "av { durationSec width height storyboard { url intervalSec count cols rows tileW tileH } } waveform { bucketSec peaks }")}"
    val revision = "id variantId number content title mediaIds authorType note video createdAt media { $media }"
    return query(
        conn,
        "query(\$id: ID!) { variant(id: \$id) { ${Gq.VARIANT.replace(Gq.MEDIA, media)} revisions { $revision } } }",
        "variant", Variant.serializer(), vars("id" to id),
    )
}
