package openpost.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** The rest of GraphQL v2 the screens read: tasks, notes, content, directories, media, notifications. */

@Serializable
public data class TaskStage(val key: String = "", val title: String = "", val status: String = "", val note: String? = null)

@Serializable
public data class TaskProgress(val stages: List<TaskStage> = emptyList(), val current: String? = null, val percent: Int? = null, val message: String? = null, val updatedAt: String = "")

@Serializable
public data class Task(
    val id: String,
    val projectId: String = "",
    /** generate | revise | publish | update_listing | verify | unschedule | check_feedback | manual */
    val type: String = "",
    /** pending | claimed | done | failed | cancelled */
    val status: String = "",
    val title: String = "",
    val instructions: String? = null,
    val publicationId: String? = null,
    val variantId: String? = null,
    val accountIds: List<String> = emptyList(),
    val runAt: String = "",
    val workerId: String? = null,
    val workerName: String? = null,
    val attempt: Int = 0,
    val lastError: String? = null,
    val createdAt: String = "",
    val finishedAt: String? = null,
    val progress: TaskProgress? = null,
    val lastActivityAt: String? = null,
    val openQuestionCount: Int = 0,
    /** The posts an ideas run has made; asked for on the task's screen only. */
    val madePublications: List<PublicationInfo> = emptyList(),
    /** What the task is about (only in the list query): platform, format, text, media for the card. */
    val variant: Variant? = null,
)

@Serializable
public data class TaskPage(val items: List<Task> = emptyList(), val total: Int = 0)

@Serializable
public data class QuestionOption(
    val label: String = "",
    val description: String? = null,
    /** Ticked in advance: what the agent expects to be chosen. */
    val recommended: Boolean? = null,
)

@Serializable
public data class QuestionAnswer(val selected: List<String> = emptyList(), val text: String? = null)

@Serializable
public data class TaskQuestion(
    val id: String,
    val taskId: String = "",
    val projectId: String = "",
    val header: String? = null,
    val question: String = "",
    val options: List<QuestionOption> = emptyList(),
    /** ideas = which ideas of a content plan run to write; null = an ordinary question. */
    val kind: String? = null,
    val multiSelect: Boolean = false,
    val allowOther: Boolean = true,
    /** open | answered | cancelled */
    val status: String = "",
    val answer: QuestionAnswer? = null,
    val createdAt: String = "",
    val task: Task? = null,
)

@Serializable
public data class TaskLogEntry(val id: String, val kind: String = "", val level: String = "", val message: String = "", val actorType: String = "", val createdAt: String = "")

@Serializable
public data class TaskChunk(val chunkId: String, val version: Int? = null, val name: String = "", val kind: String? = null, val note: String? = null, val deleted: Boolean = false)

@Serializable
public data class TaskContext(
    val task: Task,
    val accounts: List<AccountBrief> = emptyList(),
    val variant: Variant? = null,
    val publication: PublicationInfo? = null,
    val lastFeedback: String? = null,
    val questions: List<TaskQuestion> = emptyList(),
    val chunks: List<TaskChunk> = emptyList(),
    val log: List<TaskLogEntry> = emptyList(),
)

@Serializable
public data class Notification(
    val id: String,
    val key: String = "",
    /** submitted | publish_failed | published | manual_published | task_failed | task_error | task_question */
    val kind: String = "",
    val createdAt: String = "",
    val projectId: String = "",
    val publicationId: String? = null,
    val publicationName: String? = null,
    val variantId: String? = null,
    val taskId: String? = null,
    val taskTitle: String? = null,
    val accountName: String? = null,
    val socialNetwork: String? = null,
    val comment: String? = null,
)

@Serializable
public data class NoteMessage(val actorType: String = "", val text: String = "", val status: String? = null, val at: String = "")

@Serializable
public data class NoteChunkRef(val id: String, val name: String = "", val kind: String = "")

/** An edit at a moment of a video (or a mark on a picture, `mediaKind = image`). */
@Serializable
public data class VideoNote(
    val id: String,
    val mediaKind: String? = null,
    val variantId: String = "",
    /** The revision it was written on. */
    val revisionId: String? = null,
    val revisionNumber: Int? = null,
    val mediaId: String? = null,
    /** comment | text | image | audio | chunk */
    val kind: String = "comment",
    val startSec: Double = 0.0,
    val endSec: Double? = null,
    val text: String? = null,
    /** The picture or sound of an «image» / «audio» edit. */
    val assetMediaId: String? = null,
    val asset: Media? = null,
    val chunk: NoteChunkRef? = null,
    val props: JsonObject = JsonObject(emptyMap()),
    /** open | done | declined */
    val status: String = "open",
    /** true: for every platform with this video; false: only for [variantId]. */
    val shared: Boolean = true,
    /** When the person sent it to the agent; null while it is a draft. */
    val sentAt: String? = null,
    val reply: String? = null,
    /** The revision the agent settled it in; there it may sit at [newStartSec]–[newEndSec]. */
    val resolvedRevisionId: String? = null,
    val newStartSec: Double? = null,
    val newEndSec: Double? = null,
    val thread: List<NoteMessage> = emptyList(),
    val authorType: String = "",
    val createdAt: String = "",
)

@Serializable
public data class Topic(
    val id: String,
    val name: String = "",
    val color: String? = null,
    val prompt: String? = null,
    val expectedOutput: String? = null,
    val formats: List<String> = emptyList(),
)

@Serializable
public data class Audience(val id: String, val name: String = "", val description: String? = null, val language: String? = null, val accounts: List<AccountBrief> = emptyList())

@Serializable
public data class PostType(val id: String, val name: String = "", val description: String? = null, val accountIds: List<String> = emptyList(), val isDefault: Boolean = false)

@Serializable
public data class Account(
    val id: String,
    val name: String = "",
    val socialNetwork: String = "",
    val category: String = "",
    val url: String? = null,
    val postingDescription: String? = null,
    val cadence: String? = null,
    val isActive: Boolean = true,
    /** agent | openpost | human */
    val publishMode: String = "",
    val senderConfigured: Boolean = false,
    val formats: List<String> = emptyList(),
    val audienceId: String? = null,
    val language: String? = null,
    val postTime: String? = null,
    val feedbackCheck: String = "off",
)

@Serializable
public data class ChunkVersion(val id: String, val number: Int = 0, val text: String? = null, val usage: String? = null, val media: List<Media> = emptyList(), val note: String? = null, val createdAt: String = "")

@Serializable
public data class ChunkBindings(val formats: List<String> = emptyList(), val networks: List<String> = emptyList())

@Serializable
public data class Chunk(
    val id: String,
    val name: String = "",
    val kind: String = "",
    val required: Boolean = false,
    val auto: Boolean = false,
    val isActive: Boolean = true,
    val bindings: ChunkBindings = ChunkBindings(),
    val currentVersion: ChunkVersion? = null,
    val versions: List<ChunkVersion> = emptyList(),
)

@Serializable
public data class PlanSchedule(val frequency: String = "weekly", val time: String = "10:00", val weekdays: List<Int>? = null, val monthDay: Int? = null)

@Serializable
public data class ContentPlan(
    val id: String,
    val name: String = "",
    val isActive: Boolean = true,
    val cron: String = "",
    val schedule: PlanSchedule? = null,
    val brief: String = "",
    val topicId: String? = null,
    val postTypeId: String? = null,
    val nextRunAt: String? = null,
    val lastRunAt: String? = null,
    val nextRuns: List<String> = emptyList(),
    val accounts: List<AccountBrief> = emptyList(),
    /** How many ideas a run proposes and how many of them become posts; 1 and 1 = it writes straight away. */
    val ideas: Int = 1,
    val picks: Int = 1,
    val askIdeas: Boolean = true,
    /** What the plan asks its runs to be made with. */
    val exec: ExecProfile? = null,
) {
    public val ideasMode: Boolean get() = ideas > 1 || picks > 1
}

/** Who does the work: program · model · effort; titles come from the server's catalogue. */
@Serializable
public data class ExecProfile(
    val harness: String? = null,
    val model: String? = null,
    val effort: String? = null,
    val harnessTitle: String? = null,
    val modelTitle: String? = null,
    val effortTitle: String? = null,
)

@Serializable
public data class IdTitle(val id: String, val title: String = "")

@Serializable
public data class CatalogHarness(val key: String, val title: String = "", val models: List<IdTitle> = emptyList())

@Serializable
public data class ExecCatalog(val harnesses: List<CatalogHarness> = emptyList(), val efforts: List<IdTitle> = emptyList())

@Serializable
public data class Capability(val harness: String = "", val harnessTitle: String = "", val models: List<String> = emptyList())

@Serializable
public data class RunWorker(
    val status: String = "",
    val scope: String? = null,
    val allowedProjectIds: List<String> = emptyList(),
    val capabilities: List<Capability> = emptyList(),
)

/** What a run can be made with: the catalogue and what the agents announced. */
@Serializable
public data class RunOptions(val execCatalog: ExecCatalog = ExecCatalog(), val workers: List<RunWorker> = emptyList())

@Serializable
public data class Worker(
    val id: String,
    val name: String = "",
    val keyPrefix: String = "",
    val status: String = "",
    val lastSeenAt: String? = null,
    val connection: String = "",
    val openTaskCount: Int = 0,
)

@Serializable
public data class IssuedWorkerKey(val worker: Worker, val key: String, val header: String = "", val mcpUrl: String = "")

@Serializable
public data class MediaPage(val items: List<Media> = emptyList(), val total: Int = 0)

@Serializable
public data class MediaUploadInfo(val url: String = "", val method: String = "POST", val maxImageBytes: Double = 0.0, val maxVideoBytes: Double = 0.0, val allowedMimeTypes: List<String> = emptyList())

@Serializable
public data class VariantPage(val items: List<Variant> = emptyList(), val total: Int = 0)
