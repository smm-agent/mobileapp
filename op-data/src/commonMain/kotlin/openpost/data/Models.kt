package openpost.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/** The models as GraphQL v2 returns them (layers/app-openpost/graphql/v2/schema.ts). Only what the screens read. */

@Serializable
public data class ProjectCounters(
    val tasksOpen: Int = 0,
    val pendingReview: Int = 0,
    val needsHelp: Int = 0,
    val publishedLast7d: Int = 0,
)

@Serializable
public data class Project(
    val id: String,
    val name: String = "",
    val description: String? = null,
    val agentPrompt: String? = null,
    val timezone: String = "",
    val counters: ProjectCounters = ProjectCounters(),
    val networks: List<String> = emptyList(),
    val nextPlanRunAt: String? = null,
)

@Serializable
public data class AccountBrief(
    val id: String,
    val name: String = "",
    val socialNetwork: String = "",
    val category: String = "",
    val url: String? = null,
    val publishMode: String = "",
    val formats: List<String> = emptyList(),
    val language: String? = null,
)

/** Frames of a video in one sprite: [count] tiles of [tileW]×[tileH], [cols] in a row, one every [intervalSec]. */
@Serializable
public data class Storyboard(val url: String, val intervalSec: Double = 1.0, val count: Int = 0, val cols: Int = 1, val rows: Int = 1, val tileW: Int = 0, val tileH: Int = 0)

@Serializable
public data class Waveform(val bucketSec: Double = 0.05, val peaks: List<Float> = emptyList())

@Serializable
public data class MediaAv(
    val durationSec: Double? = null,
    val width: Int? = null,
    val height: Int? = null,
    val storyboard: Storyboard? = null,
)

@Serializable
public data class Media(
    val id: String,
    val projectId: String = "",
    val variantId: String? = null,
    val name: String = "",
    /** image | video | audio | document */
    val kind: String = "",
    val source: String = "",
    val mimeType: String = "",
    val size: Long = 0,
    val status: String = "",
    val url: String = "",
    val previewUrl: String? = null,
    val av: MediaAv? = null,
    val waveform: Waveform? = null,
    val createdAt: String = "",
) {
    val isVideo: Boolean get() = kind == "video" || mimeType.startsWith("video/")
    val isImage: Boolean get() = kind == "image" || mimeType.startsWith("image/")
}

@Serializable
public data class Revision(
    val id: String,
    val variantId: String = "",
    val number: Int = 0,
    val content: String = "",
    val title: String? = null,
    val mediaIds: List<String> = emptyList(),
    val media: List<Media> = emptyList(),
    /** agent | human */
    val authorType: String = "",
    val note: String? = null,
    /** The agent's edit data of a video revision, `{scenes, subtitles}`: read it through [edit]. */
    val video: JsonElement? = null,
    val createdAt: String = "",
) {
    /** Scenes and subtitles of this revision, as the site's timeline draws them; empty when there are none. */
    val edit: RevisionVideo get() = RevisionVideo.of(video)
}

/** A piece of a video: a scene (its label) or a subtitle (its text). Times in seconds. */
public data class VideoSpan(val start: Double, val end: Double, val text: String)

public data class RevisionVideo(val scenes: List<VideoSpan> = emptyList(), val subtitles: List<VideoSpan> = emptyList()) {
    public companion object {
        /** The stored JSON — an object, or the same as a string on some servers — never throws. */
        public fun of(value: JsonElement?): RevisionVideo {
            var v = value
            if (v is JsonPrimitive && v.isString) v = runCatching { OpJson.parseToJsonElement(v.content) }.getOrNull()
            val o = v as? JsonObject ?: return RevisionVideo()
            fun spans(key: String, text: String): List<VideoSpan> = (o[key] as? JsonArray).orEmpty().mapNotNull { item ->
                val i = item as? JsonObject ?: return@mapNotNull null
                val start = (i["start"] as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
                val end = (i["end"] as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
                VideoSpan(start, end, (i[text] as? JsonPrimitive)?.contentOrNull.orEmpty())
            }.sortedBy { it.start }
            return RevisionVideo(spans("scenes", "label"), spans("subtitles", "text"))
        }
    }
}

@Serializable
public data class PublicationInfo(
    val id: String,
    val name: String = "",
    val projectId: String = "",
)

@Serializable
public data class Variant(
    val id: String,
    val publicationId: String = "",
    val publication: PublicationInfo? = null,
    val accountId: String? = null,
    val account: AccountBrief? = null,
    /** draft | pending_review | changes_requested | approved | scheduled | published | failed | rejected … */
    val status: String = "",
    val content: String = "",
    val mediaIds: List<String> = emptyList(),
    val media: List<Media> = emptyList(),
    val scheduledAt: String? = null,
    val effectiveScheduledAt: String? = null,
    val currentRevisionId: String? = null,
    val currentRevisionNumber: Int? = null,
    val currentRevision: Revision? = null,
    val approvedRevisionId: String? = null,
    val approvedAt: String? = null,
    val externalUrl: String? = null,
    val screenshotUrl: String? = null,
    val publishedAt: String? = null,
    val platformScheduledAt: String? = null,
    val publishMode: String = "",
    /** post | short | video | story | video_note */
    val format: String = "",
    val errorReason: String? = null,
    val needsHuman: Boolean = false,
    val openTaskId: String? = null,
    val waitingSince: String? = null,
    val revisions: List<Revision> = emptyList(),
    val events: List<ReviewEvent> = emptyList(),
) {
    val network: String get() = account?.socialNetwork.orEmpty()
    val video: Media? get() = media.firstOrNull { it.isVideo }
}

@Serializable
public data class TopicBrief(val id: String, val name: String = "", val color: String? = null)

@Serializable
public data class Publication(
    val id: String,
    val projectId: String = "",
    val name: String = "",
    val topicId: String? = null,
    val topic: TopicBrief? = null,
    val scheduledAt: String? = null,
    val rollup: String = "",
    val variants: List<Variant> = emptyList(),
)

@Serializable
public data class ReviewQueueGroup(val publication: Publication, val variants: List<Variant> = emptyList())

@Serializable
public data class ReviewQueue(val groups: List<ReviewQueueGroup> = emptyList(), val total: Int = 0)

@Serializable
public data class PublicationPage(val items: List<Publication> = emptyList(), val total: Int = 0)

@Serializable
public data class ReviewEvent(
    val id: String,
    val variantId: String = "",
    val revisionId: String? = null,
    /** created | revision_added | submitted | approved | changes_requested | rejected | commented | published | … */
    val action: String = "",
    val fromStatus: String? = null,
    val toStatus: String? = null,
    val comment: String? = null,
    /** user | agent | system */
    val actorType: String = "",
    val userId: Int? = null,
    val workerId: String? = null,
    val taskId: String? = null,
    val createdAt: String = "",
)

@Serializable
public data class SaveRevisionResult(val revision: Revision, val variant: Variant)

/** The variant a new platform is made from. */
@Serializable
public data class AdaptSource(
    val variantId: String,
    val name: String = "",
    val language: String? = null,
    val status: String = "",
    val format: String = "",
    val approved: Boolean = false,
)

/** An edit or a chunk of the publication's other platforms that could go into a new one. */
@Serializable
public data class AdaptItem(
    /** chunk:<id> | edit:<id> */
    val key: String,
    val kind: String = "",
    val title: String = "",
    val detail: String = "",
    val from: List<String> = emptyList(),
    val fromLanguage: String? = null,
    /** Its text is put into the new platform's language. */
    val translate: Boolean = false,
    /** The default: carried over. */
    val include: Boolean = false,
    /** Why it is skipped, or a remark on an included one. */
    val reason: String? = null,
)

@Serializable
public data class AdaptPlan(
    val language: String? = null,
    val source: AdaptSource? = null,
    val items: List<AdaptItem> = emptyList(),
)

@Serializable
public data class AdaptResult(val taskId: String = "", val variant: Variant)

/** A video note's status only — enough to count the ones the person has not dealt with. */
@Serializable
public data class NoteStatus(val status: String = "", val sentAt: String? = null)

/** A variant waiting for review whose edits were placed but not sent to the agent yet. */
@Serializable
public data class UnsentEdits(
    val variantId: String,
    val publicationId: String = "",
    val publicationName: String = "",
    val accountName: String = "",
    val socialNetwork: String? = null,
    val count: Int = 0,
)
