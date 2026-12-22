package org.munassiq.app.telegram

import android.content.Context
import org.munassiq.app.ui.catalogEventTime
import org.munassiq.app.ui.technicalText
import java.time.Instant

private val lectureNumber = Regex("""(?<![\p{L}\p{N}_.])\p{Nd}+(?:\.\p{Nd}+)+(?![\p{L}\p{N}_]|\.\p{Nd})""")

internal fun telegramListingTitle(title: String): String =
    lectureNumber.replace(title) { technicalText(it.value) }

/** One moment on a single line, in Damascus time like everything else in the catalog. */
internal fun telegramMoment(context: Context, value: Instant): String =
    catalogEventTime(context, value, null, catalogZone, dayOnOwnLine = false)
