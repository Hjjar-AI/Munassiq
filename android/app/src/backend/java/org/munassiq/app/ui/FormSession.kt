package org.munassiq.app.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import org.munassiq.app.R
import java.time.DateTimeException
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId

/** Text fields that the API expects as "" rather than null when they are left empty. */
private val emptyText = setOf("phone", "contact_person", "bio", "description", "registration_contact", "registration_url", "address", "online_url")
private val phoneDigits = setOf("phone", "quiet_start", "quiet_end")

/** Everything typed into one open form. The view model keeps it, so turning the phone loses nothing and does not stop a submission. */
class FormSession(val spec: FormSpec, language: String) {
    internal var importedDraft: Pair<Long, String>? = null
    val values = mutableStateMapOf<String, String>()
    val choices = mutableStateMapOf<String, List<JSONObject>>()
    var credential by mutableStateOf<ByteArray?>(null)
    var policy by mutableStateOf<JSONObject?>(null)
    var upload: Field? = null
    var working by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var similarName by mutableStateOf(false)
    var similarConfirmed by mutableStateOf(false)
    /** The server accepted the form, and what happened is already in the view model's state. */
    var finished by mutableStateOf(false)
    /** The form changed the app's language, so the activity has to start again. */
    var restart = false

    init {
        for (field in spec.fields) values[field.key] =
            if (!spec.initial.isNull(field.key)) spec.initial.opt(field.key)?.toString().orEmpty()
            else when (field.key) {
                "time_zone" -> ZoneId.systemDefault().id
                "duration_minutes", "cancellation_cutoff_minutes" -> "60"
                "seat_limit" -> "20"
                "occurrence_count" -> "1"
                "language" -> language
                else -> if (field.type == "choice") field.choices.firstOrNull().orEmpty() else ""
            }
    }

    /** The zone that this form's dates are written in, also when the form leaves the zone out. */
    val zone: String get() = values["time_zone"] ?: spec.initial.text("time_zone").ifBlank { ZoneId.systemDefault().id }

    /** Typed values from before Android ended the process. A field the spec fills in keeps its prefilled value. */
    internal fun restoreDraft(saved: JSONObject) {
        for (field in spec.fields) {
            if (!spec.initial.isNull(field.key)) continue
            if (saved.has(field.key)) values[field.key] = saved.optString(field.key)
        }
    }

    fun ids(key: String): List<Long> = runCatching {
        JSONArray(values[key].orEmpty()).let { array -> (0 until array.length()).map { array.getLong(it) } }
    }.getOrDefault(emptyList())

    /** The request body. An [InputProblem] names the field that is empty or malformed. */
    internal fun body(context: Context): JSONObject {
        fun caption(field: Field): String {
            val resource = context.resources.getIdentifier(field.key, "string", context.packageName)
            return context.getString(if (resource != 0) resource else R.string.details)
        }
        val body = JSONObject()
        for (field in spec.fields) {
            if (field.type == "credential") continue
            val raw = values[field.key].orEmpty()
            val value = if (field.type in listOf("number", "date") || field.key in phoneDigits) normalizedInput(raw) else raw
            if (value.isBlank()) {
                if (!field.optional && field.type !in listOf("images", "image", "pdf", "boolean"))
                    throw InputProblem(context.getString(R.string.fill_in, caption(field)))
                body.put(field.key, when {
                    field.type in listOf("images", "hours") -> JSONArray()
                    field.type == "boolean" -> false
                    field.optional && field.key in emptyText -> ""
                    else -> JSONObject.NULL
                })
                continue
            }
            try {
                body.put(field.key, converted(field, value))
            } catch (failure: Exception) {
                throw InputProblem(caption(field) + ": " + localizedError(context, failure))
            }
        }
        if (spec.title == "signup") {
            if (!body.optBoolean("consent")) throw InputProblem(context.getString(R.string.accept_policy_error))
            body.put("policy_id", policy?.getLong("id") ?: throw InputProblem(context.getString(R.string.check_required)))
        }
        if (spec.title == "delete_account") {
            if (!body.optBoolean("confirm")) throw InputProblem(context.getString(R.string.fill_in, context.getString(R.string.confirm)))
            body.remove("confirm")
        }
        if (spec.title == "apply" && credential == null)
            throw InputProblem(context.getString(R.string.fill_in, context.getString(R.string.credential)))
        if (spec.title == "report") body.put("item_id", spec.initial.getLong("item_id"))
        return body
    }

    private fun converted(field: Field, value: String): Any = when (field.type) {
        "boolean" -> value == "true"
        "categories", "images", "hours" -> runCatching { JSONArray(value) }.getOrDefault(JSONArray())
        "countries", "cities", "services", "currencies", "image", "pdf" -> value.toLong()
        "number" -> when (field.key) {
            "price" -> value.toBigDecimal().also { require(it.signum() >= 0) }.toPlainString()
            "latitude", "longitude" -> value.toDouble().also { require(it.isFinite()) }
            else -> value.toInt()
        }
        "date" -> runCatching { OffsetDateTime.parse(value).toString() }.getOrElse {
            val rules = zoneRules(zone).rules
            val local = LocalDateTime.parse(value.replace(' ', 'T'))
            // Clocks that change skip some local times and repeat others.
            val offset = rules.getValidOffsets(local).singleOrNull() ?: throw DateTimeException("Ambiguous or nonexistent local time")
            OffsetDateTime.of(local, offset).toString()
        }
        else -> if (field.key in listOf("quiet_start", "quiet_end")) LocalTime.parse(value).toString() else value
    }
}

/** What just happened, in place of a generic "Saved". */
internal fun doneText(context: Context, spec: FormSpec, body: JSONObject): String = when (spec.title) {
    "signup" -> context.getString(R.string.done_signup, technicalText(body.text("email")))
    "forgot" -> context.getString(R.string.done_forgot)
    "email" -> context.getString(R.string.done_email)
    "password" -> context.getString(R.string.done_password)
    "delete_account" -> context.getString(R.string.done_delete_account)
    "feedback" -> context.getString(R.string.done_feedback)
    "report" -> context.getString(R.string.done_report)
    "apply" -> context.getString(R.string.done_apply)
    "reschedule" -> context.getString(R.string.done_reschedule)
    "remove_registration" -> context.getString(R.string.done_remove_registration)
    "new_event", "new_service", "duplicate" -> context.getString(R.string.done_created)
    "edit_event", "edit_service" -> context.getString(R.string.done_edited)
    else -> context.getString(R.string.saved)
}
