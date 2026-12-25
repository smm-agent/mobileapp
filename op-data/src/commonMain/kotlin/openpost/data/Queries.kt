package openpost.data

import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.JsonObject

private const val TASK = "id projectId type status title instructions publicationId variantId accountIds runAt workerId workerName attempt lastError createdAt finishedAt lastActivityAt openQuestionCount progress { current percent message updatedAt stages { key title status note } }"
private const val QUESTION = "id taskId projectId header question kind multiSelect allowOther status createdAt options { label description recommended } answer { selected text }"
private const val NOTE = "id mediaKind variantId revisionId revisionNumber mediaId kind startSec endSec text assetMediaId asset { id name kind mimeType url av { durationSec } } chunk { id name kind } props status shared sentAt reply resolvedRevisionId newStartSec newEndSec thread { actorType text status at } authorType createdAt"
private const val ACCOUNT_FULL = "id name socialNetwork category url postingDescription cadence isActive publishMode senderConfigured formats audienceId language postTime feedbackCheck"
private const val CHUNK_VERSION = "id number text usage note createdAt media { ${Gq.MEDIA} }"
private const val CHUNK = "id name kind required auto isActive bindings { formats networks } currentVersion { $CHUNK_VERSION }"
private const val PLAN = "id name isActive cron schedule { frequency time weekdays monthDay } brief topicId postTypeId nextRunAt lastRunAt nextRuns ideas picks askIdeas exec { harness model effort harnessTitle modelTitle effortTitle } accounts { ${Gq.ACCOUNT} }"
private const val WORKER = "id name keyPrefix status lastSeenAt connection openTaskCount"

/** A mutation or query whose answer the caller does not read. */
public suspend fun OpClient.run(conn: String, document: String, variables: JsonObject = JsonObject(emptyMap())): Result<Unit> =
    query(conn, document, variables).map { }

// ── tasks and the agents' questions ──
public suspend fun OpClient.tasks(conn: String, project: String, status: List<String>? = null, limit: Int = 100): Result<TaskPage> = query(
    conn, "query(\$f: TaskFilterInput) { tasks(filter: \$f) { total items { $TASK variant { id publicationId publication { id name projectId } account { id name socialNetwork } status format content media { id kind mimeType url previewUrl av { durationSec } } } } } }", "tasks", TaskPage.serializer(),
    vars("f" to vars(*listOfNotNull("projectId" to project, status?.let { "status" to it }, "limit" to limit).toTypedArray())),
)

public suspend fun OpClient.task(conn: String, id: String): Result<TaskContext> = query(
    conn,
    "query(\$id: ID!) { task(id: \$id) { task { $TASK madePublications { id name projectId } } accounts { ${Gq.ACCOUNT} } variant { ${Gq.VARIANT} } publication { id name projectId } lastFeedback questions { $QUESTION } chunks { chunkId version name kind note deleted } log { id kind level message actorType createdAt } } }",
    "task", TaskContext.serializer(), vars("id" to id),
)

public suspend fun OpClient.openQuestions(conn: String, project: String? = null): Result<List<TaskQuestion>> = query(
    conn, "query(\$p: ID) { taskQuestions(projectId: \$p) { $QUESTION task { $TASK } } }", "taskQuestions", ListSerializer(TaskQuestion.serializer()), vars("p" to project),
)

public suspend fun OpClient.answerQuestion(conn: String, id: String, selected: List<String>, text: String?): Result<Unit> =
    run(conn, "mutation(\$id: ID!, \$s: [String!], \$t: String) { answerTaskQuestion(id: \$id, selected: \$s, text: \$t) { id } }", vars("id" to id, "s" to selected, "t" to text))

public suspend fun OpClient.createTask(conn: String, input: JsonObject): Result<Task> =
    query(conn, "mutation(\$i: CreateTaskInput!) { createTask(input: \$i) { $TASK } }", "createTask", Task.serializer(), vars("i" to input))

public suspend fun OpClient.cancelTask(conn: String, id: String): Result<Unit> =
    run(conn, "mutation(\$id: ID!) { cancelTask(id: \$id) { id } }", vars("id" to id))

public suspend fun OpClient.completeTask(conn: String, id: String): Result<Unit> =
    run(conn, "mutation(\$id: ID!) { completeTask(id: \$id) { id } }", vars("id" to id))

// ── notifications ──
public suspend fun OpClient.notifications(conn: String, limit: Int = 50): Result<List<Notification>> = query(
    conn,
    "query(\$l: Int) { notifications(limit: \$l) { id key kind createdAt projectId publicationId publicationName variantId taskId taskTitle accountName socialNetwork comment } }",
    "notifications", ListSerializer(Notification.serializer()), vars("l" to limit),
)

// ── edits on a video / marks on a picture ──
public suspend fun OpClient.videoNotes(conn: String, variantId: String): Result<List<VideoNote>> = query(
    conn, "query(\$v: ID!) { videoNotes(variantId: \$v) { $NOTE } }", "videoNotes", ListSerializer(VideoNote.serializer()), vars("v" to variantId),
)

public suspend fun OpClient.addVideoNote(conn: String, variantId: String, input: JsonObject): Result<VideoNote> = query(
    conn, "mutation(\$v: ID!, \$i: VideoNoteInput!) { addVideoNote(variantId: \$v, input: \$i) { $NOTE } }", "addVideoNote", VideoNote.serializer(), vars("v" to variantId, "i" to input),
)

public suspend fun OpClient.updateVideoNote(conn: String, id: String, input: JsonObject): Result<VideoNote> = query(
    conn, "mutation(\$id: ID!, \$i: VideoNoteInput!) { updateVideoNote(id: \$id, input: \$i) { $NOTE } }", "updateVideoNote", VideoNote.serializer(), vars("id" to id, "i" to input),
)

public suspend fun OpClient.deleteVideoNote(conn: String, id: String): Result<Unit> =
    run(conn, "mutation(\$id: ID!) { deleteVideoNote(id: \$id) }", vars("id" to id))

public suspend fun OpClient.resolveVideoNote(conn: String, id: String, status: String, reply: String? = null): Result<Unit> =
    run(conn, "mutation(\$id: ID!, \$s: String!, \$r: String) { resolveVideoNote(id: \$id, status: \$s, reply: \$r) { id } }", vars("id" to id, "s" to status, "r" to reply))

public suspend fun OpClient.reopenVideoNote(conn: String, id: String, comment: String? = null): Result<Unit> =
    run(conn, "mutation(\$id: ID!, \$c: String) { reopenVideoNote(id: \$id, comment: \$c) { id } }", vars("id" to id, "c" to comment))

public suspend fun OpClient.replyVideoNote(conn: String, id: String, text: String): Result<Unit> =
    run(conn, "mutation(\$id: ID!, \$t: String!) { replyVideoNote(id: \$id, text: \$t) { id } }", vars("id" to id, "t" to text))

// ── content ──
public suspend fun OpClient.calendar(conn: String, project: String, from: String, to: String): Result<List<Variant>> = query(
    conn, "query(\$p: ID!, \$f: String!, \$t: String!) { calendar(projectId: \$p, from: \$f, to: \$t) { ${Gq.VARIANT} } }",
    "calendar", ListSerializer(Variant.serializer()), vars("p" to project, "f" to from, "t" to to),
)

public suspend fun OpClient.publications(conn: String, project: String, limit: Int = 100): Result<PublicationPage> = query(
    conn, "query(\$p: ID!, \$l: Int) { publications(projectId: \$p, limit: \$l) { total items { ${Gq.PUBLICATION} variants { ${Gq.VARIANT} } } } }",
    "publications", PublicationPage.serializer(), vars("p" to project, "l" to limit),
)

/**
 * The variants of «Лента»: of one project, or — [project] null — of every project this account may see on the
 * server. Newest first; the server gives at most 500 at a time.
 */
public suspend fun OpClient.feedVariants(conn: String, project: String?, status: List<String>, limit: Int = 200): Result<VariantPage> = query(
    conn, "query(\$f: VariantFilterInput) { variants(filter: \$f) { total items { ${Gq.VARIANT} } } }",
    "variants", VariantPage.serializer(),
    vars("f" to vars(*listOfNotNull(project?.let { "projectId" to it }, "status" to status, "limit" to limit.coerceIn(1, 500)).toTypedArray())),
)

public suspend fun OpClient.variants(conn: String, project: String, status: List<String>, limit: Int = 100): Result<VariantPage> = query(
    conn, "query(\$f: VariantFilterInput) { variants(filter: \$f) { total items { ${Gq.VARIANT} } } }",
    "variants", VariantPage.serializer(), vars("f" to vars("projectId" to project, "status" to status, "limit" to limit)),
)

public suspend fun OpClient.contentPlans(conn: String, project: String): Result<List<ContentPlan>> = query(
    conn, "query(\$p: ID!) { contentPlans(projectId: \$p) { $PLAN } }", "contentPlans", ListSerializer(ContentPlan.serializer()), vars("p" to project),
)

/** The catalogue of programs and models, and the agents with what they announced. */
public suspend fun OpClient.runOptions(conn: String): Result<RunOptions> =
    query(conn, "query { execCatalog workers { status scope allowedProjectIds capabilities { harness harnessTitle models } } }")
        .map { OpJson.decodeFromJsonElement(RunOptions.serializer(), it) }

/** An unscheduled run of a plan; answers with the task it made. */
public suspend fun OpClient.runPlan(conn: String, id: String, input: JsonObject): Result<String> =
    query(conn, "mutation(\$id: ID!, \$i: PlanRunInput) { runPlanNow(id: \$id, input: \$i) { taskId } }", vars("id" to id, "i" to input))
        .map { it["runPlanNow"]!!.jsonObject["taskId"]!!.jsonPrimitive.content }

// ── media ──
public suspend fun OpClient.media(conn: String, project: String, kind: String? = null, limit: Int = 100): Result<MediaPage> = query(
    conn, "query(\$p: ID!, \$k: String, \$l: Int) { media(projectId: \$p, kind: \$k, limit: \$l) { total items { ${Gq.MEDIA} } } }",
    "media", MediaPage.serializer(), vars("p" to project, "k" to kind, "l" to limit),
)

public suspend fun OpClient.mediaItem(conn: String, id: String): Result<Media> = query(
    conn, "query(\$id: ID!) { mediaItem(id: \$id) { ${Gq.MEDIA} } }",
    "mediaItem", Media.serializer(), vars("id" to id),
)

public suspend fun OpClient.deleteMedia(conn: String, id: String): Result<Unit> = run(conn, "mutation(\$id: ID!) { deleteMedia(id: \$id) }", vars("id" to id))

// ── directories ──
public suspend fun OpClient.accounts(conn: String, project: String): Result<List<Account>> = query(
    conn, "query(\$p: ID!) { accounts(projectId: \$p) { $ACCOUNT_FULL } }", "accounts", ListSerializer(Account.serializer()), vars("p" to project),
)

public suspend fun OpClient.topics(conn: String, project: String): Result<List<Topic>> = query(
    conn, "query(\$p: ID!) { topics(projectId: \$p) { id name color prompt expectedOutput formats } }", "topics", ListSerializer(Topic.serializer()), vars("p" to project),
)

public suspend fun OpClient.audiences(conn: String, project: String): Result<List<Audience>> = query(
    conn, "query(\$p: ID!) { audiences(projectId: \$p) { id name description language accounts { ${Gq.ACCOUNT} } } }", "audiences", ListSerializer(Audience.serializer()), vars("p" to project),
)

public suspend fun OpClient.postTypes(conn: String, project: String): Result<List<PostType>> = query(
    conn, "query(\$p: ID!) { postTypes(projectId: \$p) { id name description accountIds isDefault } }", "postTypes", ListSerializer(PostType.serializer()), vars("p" to project),
)

public suspend fun OpClient.chunks(conn: String, project: String): Result<List<Chunk>> = query(
    conn, "query(\$p: ID!) { chunks(projectId: \$p, includeInactive: true) { $CHUNK } }", "chunks", ListSerializer(Chunk.serializer()), vars("p" to project),
)

public suspend fun OpClient.chunk(conn: String, id: String): Result<Chunk> = query(
    conn, "query(\$id: ID!) { chunk(id: \$id) { $CHUNK versions { $CHUNK_VERSION } } }", "chunk", Chunk.serializer(), vars("id" to id),
)

/** A new text chunk of the project: its name and what it says (the first version). */
public suspend fun OpClient.createChunk(conn: String, project: String, name: String, text: String): Result<Chunk> = query(
    conn, "mutation(\$p: ID!, \$i: ChunkInput!) { createChunk(projectId: \$p, input: \$i) { $CHUNK } }", "createChunk", Chunk.serializer(),
    vars("p" to project, "i" to vars("name" to name, "kind" to "text", "text" to text)),
)

public suspend fun OpClient.workers(conn: String): Result<List<Worker>> = query(conn, "query { workers { $WORKER } }", "workers", ListSerializer(Worker.serializer()))

public suspend fun OpClient.issueWorkerKey(conn: String, name: String, projects: List<String>): Result<IssuedWorkerKey> = query(
    conn, "mutation(\$n: String!, \$p: [ID!]) { issueWorkerKey(name: \$n, allowedProjectIds: \$p) { key header mcpUrl worker { $WORKER } } }",
    "issueWorkerKey", IssuedWorkerKey.serializer(), vars("n" to name, "p" to projects),
)

public suspend fun OpClient.setWorkerStatus(conn: String, id: String, status: String): Result<Unit> =
    run(conn, "mutation(\$id: ID!, \$s: String!) { setWorkerStatus(id: \$id, status: \$s) { id } }", vars("id" to id, "s" to status))

/** `POST /api/media/upload?projectId=&name=` with the file itself as the body; answers with the new Media. */
public suspend fun OpClient.uploadMedia(conn: String, project: String, name: String, mimeType: String, bytes: ByteArray): Result<Media> {
    val server = serverOf(conn) ?: return Result.failure(OpError("no_connection", "no such connection"))
    val token = session.token(conn) ?: return Result.failure(OpError("unauthorized", "sign in", status = 401))
    return runCatching {
        val response = http.post("$server/api/media/upload") {
            url.parameters.append("projectId", project)
            url.parameters.append("name", name)
            header(io.ktor.http.HttpHeaders.Authorization, "Bearer $token")
            header(io.ktor.http.HttpHeaders.ContentType, mimeType)
            timeout { requestTimeoutMillis = 600_000; socketTimeoutMillis = 120_000 }
            setBody(bytes)
        }
        val text = response.bodyAsText()
        if (response.status.value >= 300) {
            val message = runCatching { OpJson.parseToJsonElement(text).jsonObject["error"]?.let { e -> (e as? JsonObject)?.get("message")?.jsonPrimitive?.content ?: e.jsonPrimitive.content } }.getOrNull()
            throw OpError("upload", message ?: "HTTP ${response.status.value}", status = response.status.value)
        }
        OpJson.decodeFromString(Media.serializer(), text)
    }
}
