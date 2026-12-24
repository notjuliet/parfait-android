package social.parfait.kit

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Reading what servers send, leniently, as ParfaitKit's decoders do: a field that isn't what it
 * should be is as good as missing, and one post gone wrong (a record its author wrote by hand, a
 * shape newer than this app) doesn't take the page with it. Records are read from their JSON
 * by hand, field by field, rather than by generated serializers that refuse the lot.
 */
val ParfaitJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

/** What couldn't be read: a field missing or of the wrong kind where it can't be done without. */
class Malformed(what: String) : Exception(what)

internal fun JsonElement?.asObject(): JsonObject? = this as? JsonObject

internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

internal fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray

/** A string, only if it's one: a number where a string goes is no string. */
internal fun JsonObject.str(key: String): String? = this[key].stringValue

internal val JsonElement?.stringValue: String?
    get() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

internal fun JsonObject.int(key: String): Int? =
    (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.let { it.longOrNull?.toInt() ?: it.doubleOrNull?.takeIf { d -> d % 1.0 == 0.0 }?.toInt() }

internal fun JsonObject.double(key: String): Double? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull

internal fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull

/** A list of strings, as long as every one is a string. */
internal fun JsonObject.strings(key: String): List<String>? {
    val array = arr(key) ?: return null
    return array.map { it.stringValue ?: return null }
}

internal fun JsonObject.need(key: String): String = str(key) ?: throw Malformed("no $key")

internal fun JsonObject.needObject(key: String): JsonObject = obj(key) ?: throw Malformed("no $key")

/** What an object in a union says it is (`$type`), if it says. */
internal val JsonObject.lexiconType: String? get() = str("\$type")

/** A list read item by item, leaving out what can't be read. */
internal fun <T> JsonArray?.lenient(read: (JsonObject) -> T): List<T> =
    this?.mapNotNull { element -> (element as? JsonObject)?.let { runCatching { read(it) }.getOrNull() } } ?: emptyList()

internal fun JsonObject.date(key: String): Instant? = str(key)?.let(ATProtoDate::parse)

internal fun JsonObject.with(vararg fields: Pair<String, JsonElement?>): JsonObject =
    JsonObject(this + fields.mapNotNull { (key, value) -> value?.let { key to it } })

internal fun json(vararg fields: Pair<String, Any?>): JsonObject = JsonObject(
    fields.mapNotNull { (key, value) -> value?.let { key to toJson(it) } }.toMap()
)

/** With a field set, or taken out where it's null. */
internal fun JsonObject.setting(key: String, value: JsonElement?): JsonObject = if (value == null) JsonObject(this - key) else JsonObject(this + (key to value))

internal fun toJson(value: Any?): JsonElement = when (value) {
    null -> JsonNull
    is JsonElement -> value
    is String -> JsonPrimitive(value)
    is Number -> JsonPrimitive(value)
    is Boolean -> JsonPrimitive(value)
    is Map<*, *> -> JsonObject(value.entries.associate { (key, item) -> key.toString() to toJson(item) })
    is Iterable<*> -> JsonArray(value.map(::toJson))
    else -> throw IllegalArgumentException("not JSON: $value")
}

/** Dates as atproto writes them: RFC 3339, with or without a fraction of a second, of any length. */
object ATProtoDate {
    private val fraction = Regex("""\.(\d+)""")

    fun parse(text: String): Instant? {
        // Read to the millisecond, as Foundation reads it on iOS: the fraction cut or padded to three.
        val cut = fraction.find(text)?.let { match ->
            text.replaceRange(match.range, "." + match.groupValues[1].take(3).padEnd(3, '0'))
        } ?: text
        return try {
            OffsetDateTime.parse(cut, DateTimeFormatter.ISO_OFFSET_DATE_TIME).toInstant()
        } catch (_: DateTimeParseException) {
            null
        }
    }

    private val written = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

    /** As records write a moment: ISO 8601, to the millisecond, in UTC. */
    fun format(instant: Instant): String = written.format(instant)
}

/** A moment as records write it. */
val Instant.atproto: String get() = ATProtoDate.format(this)
