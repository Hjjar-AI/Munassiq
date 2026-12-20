package org.munassiq.app.telegram

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import org.munassiq.app.R
import org.munassiq.app.ui.*
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

import java.util.Locale
import java.util.UUID

@Composable
internal fun TelegramListingEditor(
    listing: Listing?, kind: ListingKind, duplicate: Boolean, categories: List<Category>, busy: Boolean, canSave: Boolean, places: List<String>,
    map: suspend (MapPin) -> ImageBitmap?, demo: Boolean, onDirty: (Boolean) -> Unit, onSave: (Listing) -> Unit
) {
    val source = remember { listing }
    val newId = rememberSaveable { UUID.randomUUID().toString() }
    val original = remember(source, duplicate, kind) {
        when { source == null -> Listing(id = newId, kind = kind); duplicate -> source.copy(id = newId); else -> source }
    }
    var title by rememberSaveable { mutableStateOf(original.title) }
    var description by rememberSaveable { mutableStateOf(original.description) }
    var location by rememberSaveable { mutableStateOf(original.location) }
    var start by rememberSaveable { mutableStateOf(original.start?.localText().orEmpty()) }
    var end by rememberSaveable { mutableStateOf(original.end?.localText().orEmpty()) }
    var showDates by rememberSaveable { mutableStateOf(kind == ListingKind.EVENT || original.start != null) }
    var pinText by rememberSaveable { mutableStateOf(original.mapPin?.coordinateText().orEmpty()) }
    var contacts by rememberSaveable { mutableStateOf(original.contactLinks.joinToString("\n")) }
    var selected by rememberSaveable { mutableStateOf(ArrayList(original.categoryIds)) }
    var service by rememberSaveable { mutableStateOf(original.serviceType?.name.orEmpty()) }
    var note by rememberSaveable { mutableStateOf(original.serviceTypeNote) }
    var price by rememberSaveable { mutableStateOf(original.price) }
    var currency by rememberSaveable { mutableStateOf(original.currency) }
    var speaker by rememberSaveable { mutableStateOf(original.speaker) }
    var topic by rememberSaveable { mutableStateOf(original.topic) }
    var online by rememberSaveable { mutableStateOf(original.online) }
    var registration by rememberSaveable { mutableStateOf(original.registration) }
    var pdf by rememberSaveable { mutableStateOf(original.pdf) }
    var hoursZone by rememberSaveable { mutableStateOf(original.hours?.zone ?: "Asia/Damascus") }
    var hours by rememberSaveable { mutableStateOf(ArrayList(DayOfWeek.values().map { day ->
        original.hours?.weekly?.get(day).orEmpty().joinToString("; ") { "${clockMinutes(it.start)}–${clockMinutes(it.end)}" }
    })) }
    var showHours by rememberSaveable { mutableStateOf(original.hours != null) }
    var showMap by rememberSaveable { mutableStateOf(false) }
    var showErrors by rememberSaveable { mutableStateOf(false) }
    val contactList = contacts.lineSequence().map(String::trim).filter(String::isNotBlank).map { value ->
        when { ':' in value -> value; '@' in value -> "mailto:$value"; else -> "tel:$value" }
    }.distinct().toList()
    val error = stringResource(R.string.tg_form_invalid)
    val first = runCatching { formInstant(start) }
    val last = runCatching { formInstant(end) }
    val pin = remember(pinText) { runCatching { MapPin.fromText(pinText) } }
    val workHours = remember(hours, hoursZone, showHours) { runCatching {
        if (!showHours) null else {
            val windows = DayOfWeek.values().mapIndexedNotNull { index, day ->
                hours[index].trim().takeIf(String::isNotEmpty)?.let { text ->
                    day to text.split(';').map { interval ->
                        val parts = interval.trim().split('–', '-')
                        require(parts.size == 2)
                        HoursWindow(parseClock(parts[0]), parseClock(parts[1]))
                    }
                }
            }.toMap()
            ServiceHours(hoursZone.trim(), windows).also(ServiceHours::validate)
        }
    } }
    val candidate = original.copy(title = title.trim(), description = description.trim(), location = location.trim(),
        start = if (showDates) first.getOrNull() else null, end = if (showDates) last.getOrNull() else null,
        contact = "", contacts = contactList, mapPin = pin.getOrNull(), categoryIds = selected.toSet(),
        serviceType = service.takeIf(String::isNotEmpty)?.let(ServiceType::valueOf), serviceTypeNote = note.trim(),
        hours = workHours.getOrNull(), price = price.trim().asciiDigits(), currency = currency.trim().uppercase(Locale.ROOT), speaker = speaker.trim(),
        topic = topic.trim(), online = online.trim(), registration = registration.trim(), pdf = pdf.trim())
    val dirty = candidate.copy(contact = original.contact, contacts = original.contacts) != original ||
        contactList != original.contactLinks || pin.isFailure || workHours.isFailure || first.isFailure || last.isFailure
    LaunchedEffect(dirty) { onDirty(dirty) }
    val context = LocalContext.current
    val locale = context.resources.configuration.locales[0]
    var choosePlace by rememberSaveable { mutableStateOf(false) }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxSize().imePadding()) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeader(stringResource(R.string.tg_basics))
                BoundedField(R.string.title, title, { title = it }, 160, showErrors, required = true)
                BoundedField(R.string.description, description, { description = it }, 4000, showErrors, multiline = true)
                if (categories.isNotEmpty()) {
                    SectionHeader(stringResource(R.string.tg_category))
                    MultiChoiceChips(categories.map { it.id to it.name }, selected.toSet()) { id, checked ->
                        selected = ArrayList(if (checked) (selected + id).distinct().take(20) else selected - id)
                    }
                }
                Text(stringResource(R.string.tg_privacy_short), style = MaterialTheme.typography.bodySmall)
                SectionHeader(stringResource(R.string.tg_when))
                if (kind == ListingKind.SERVICE) ToggleRow(stringResource(R.string.tg_optional_dates), showDates) { showDates = it }
                if (showDates) {
                    val startError = first.isFailure || kind == ListingKind.EVENT && first.getOrNull() == null
                    val endError = last.isFailure || last.getOrNull()?.let { until -> first.getOrNull()?.let { until <= it } ?: true } == true
                    ListingDateField(stringResource(R.string.tg_date_start), start, if (showErrors && startError) error else null) { value ->
                        start = value
                        if (kind == ListingKind.EVENT && end.isBlank()) end = runCatching { formInstant(value)?.plusSeconds(3600)?.localText().orEmpty() }.getOrDefault("")
                    }
                    ListingDateField(stringResource(R.string.tg_date_end), end, if (showErrors && endError) error else null) { end = it }
                }
                SectionHeader(stringResource(R.string.tg_place))
                BoundedField(R.string.tg_place, location, { location = it }, 300, showErrors)
                if (places.any { it.isNotBlank() }) OutlinedButton(onClick = { choosePlace = true }) {
                    Text(stringResource(R.string.tg_choose_existing_place))
                }
                CatalogField(stringResource(R.string.tg_pin_input), pinText, { pinText = it }, ltr = true,
                    keyboard = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
                    error = stringResource(R.string.tg_map_coordinates_invalid).takeIf { showErrors && pin.isFailure })
                OutlinedButton(onClick = { showMap = !showMap }) {
                    Text(stringResource(if (showMap) R.string.close else R.string.tg_pick_map))
                }
                if (showMap) MapPicker(pin.getOrNull(), demo, map) { pinText = it.coordinateText(); showMap = false }
                SectionHeader(stringResource(R.string.tg_contacts))
                CatalogField(stringResource(R.string.tg_contacts_hint), contacts, { contacts = it }, singleLine = false, ltr = true,
                    keyboard = KeyboardOptions(imeAction = ImeAction.Default), minLines = 2,
                    error = stringResource(R.string.tg_invalid_contact).takeIf { showErrors && (contactList.size > 8 || contactList.any { !validContact(it) }) })
                if (kind == ListingKind.SERVICE) {
                    SectionHeader(stringResource(R.string.tg_service_details))
                    TelegramChoice(stringResource(R.string.tg_service_type), listOf("" to stringResource(R.string.tg_optional)) +
                        ServiceType.entries.map { it.name to stringResource(it.labelId()) }, service) { service = it }
                    BoundedField(R.string.tg_service_note, note, { note = it }, 100, showErrors)
                    ToggleRow(stringResource(R.string.tg_service_hours), showHours) { showHours = it }
                    if (showHours) {
                        CatalogField(stringResource(R.string.tg_hours_timezone), hoursZone, { hoursZone = it }, ltr = true,
                            example = "Asia/Damascus",
                            error = error.takeIf { showErrors && hoursZone.trim() !in ZoneId.getAvailableZoneIds() })
                        WeeklyHoursEditor(hours, locale) { hours = it }
                        if (showErrors && workHours.isFailure) Text(error, color = MaterialTheme.colorScheme.error)
                    }
                    CatalogField(stringResource(R.string.tg_price), price, { price = it }, ltr = true,
                        keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        error = error.takeIf { showErrors && price.isNotBlank() && !price.asciiDigits().trim().matches(Regex("[0-9]{1,9}(\\.[0-9]{1,2})?")) })
                    CatalogField(stringResource(R.string.tg_currency), currency, { currency = it }, ltr = true,
                        example = "SYP, USD, EUR",
                        keyboard = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                        error = error.takeIf { showErrors && (price.isNotBlank() != currency.isNotBlank() || currency.isNotBlank() &&
                            runCatching { java.util.Currency.getInstance(currency.trim().uppercase(Locale.ROOT)) }.isFailure) })
                } else {
                    SectionHeader(stringResource(R.string.tg_event_details))
                    BoundedField(R.string.tg_speaker, speaker, { speaker = it }, 160, showErrors)
                    BoundedField(R.string.tg_topic, topic, { topic = it }, 160, showErrors)
                    for ((key, field) in listOf(R.string.tg_online_link to online, R.string.tg_registration_link to registration, R.string.tg_pdf_link to pdf)) {
                        CatalogField(stringResource(key), field, { input -> when (key) {
                            R.string.tg_online_link -> online = input
                            R.string.tg_registration_link -> registration = input
                            else -> pdf = input
                        } }, ltr = true, error = error.takeIf { showErrors && field.isNotBlank() && !validHttps(field.trim()) },
                            keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done))
                    }
                }
            }
            Surface(tonalElevation = 2.dp) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    if (showErrors) Text(error, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                    ProgressButton(stringResource(R.string.tg_save_draft), onClick = {
                        val valid = pin.isSuccess && (!showDates || first.isSuccess && last.isSuccess) && workHours.isSuccess &&
                            runCatching { candidate.validate() }.isSuccess
                        showErrors = !valid
                        if (valid) onSave(candidate)
                    }, Modifier.fillMaxWidth(), canSave, busy)
                }
            }
        }
    }
    if (choosePlace) CatalogPlaces(places, { choosePlace = false }) {
        location = it
        choosePlace = false
    }
}

@Composable
private fun BoundedField(caption: Int, value: String, edit: (String) -> Unit, max: Int, showErrors: Boolean,
                         required: Boolean = false, multiline: Boolean = false) {
    CatalogField(stringResource(caption), value, edit, singleLine = !multiline,
        minLines = if (multiline) 3 else 1, keyboard = KeyboardOptions(imeAction = if (multiline) ImeAction.Default else ImeAction.Next),
        error = stringResource(R.string.tg_field_invalid, max).takeIf { showErrors && (value.length > max || required && value.isBlank()) },
        supporting = if (value.length >= max * 4 / 5) "${value.length} / $max" else null)
}

@Composable
private fun ListingDateField(caption: String, value: String, error: String?, change: (String) -> Unit) {
    val locale = LocalContext.current.resources.configuration.locales[0]
    val date = runCatching { formInstant(value)?.atZone(catalogZone)?.toLocalDateTime() }.getOrNull()
    CatalogDateTimeField(caption, value, date ?: LocalDateTime.now(catalogZone),
        date?.let { catalogDateTime(it, locale) } ?: value, "2026-12-20 18:30",
        error = error, onManual = change, onPick = { change(it.format(listingInputFormat)) })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CatalogPlaces(places: List<String>, close: () -> Unit, select: (String) -> Unit) {
    var search by rememberSaveable { mutableStateOf("") }
    val distinct = remember(places) {
        places.map(String::trim).filter(String::isNotEmpty).distinctBy(::catalogSearchKey).sorted()
    }
    val matching = remember(distinct, search) {
        val key = catalogSearchKey(search)
        distinct.filter { catalogSearchKey(it).contains(key) }
    }
    ModalBottomSheet(onDismissRequest = close) {
        Column(Modifier.fillMaxWidth().padding(CatalogGutter), verticalArrangement = Arrangement.spacedBy(CatalogGap)) {
            SectionHeader(stringResource(R.string.tg_choose_existing_place))
            CatalogSearch(search) { search = it }
            if (matching.isEmpty()) Text(stringResource(R.string.tg_no_places))
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(matching, key = { it }) { place ->
                    ActionRow("map", place) { select(place) }
                }
            }
        }
    }
}

@Composable
private fun WeeklyHoursEditor(hours: List<String>, locale: Locale, change: (ArrayList<String>) -> Unit) {
    var copyDay by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val days = (0L..6L).map(DayOfWeek.SATURDAY::plus)
    fun update(day: DayOfWeek, ranges: List<HoursWindow>) = change(ArrayList(hours).apply {
        set(day.ordinal, ranges.joinToString("; ") { "${clockMinutes(it.start)}–${clockMinutes(it.end)}" })
    })
    GroupCard {
        for ((position, day) in days.withIndex()) key(day) {
            if (position > 0) RowDivider()
            val ranges = remember(hours[day.ordinal]) {
                hours[day.ordinal].split(';').filter(String::isNotBlank).mapNotNull { range ->
                    val values = range.split('–')
                    runCatching { HoursWindow(parseClock(values[0]), parseClock(values[1])) }.getOrNull()
                }
            }
            val summary = if (ranges.isEmpty()) stringResource(R.string.tg_closed_day) else
                ranges.joinToString { technicalText("${clockMinutes(it.start)}–${clockMinutes(it.end)}") }
            val expanded = editing == day.name
            CatalogScheduleDay(day.getDisplayName(java.time.format.TextStyle.FULL, locale), summary, expanded,
                onToggle = { editing = if (expanded) null else day.name }) {
                ranges.forEachIndexed { index, range ->
                    fun set(value: HoursWindow) = update(day, ranges.toMutableList().apply { set(index, value) })
                    CatalogTimeRange(start = { modifier ->
                        CatalogTimeButton(stringResource(R.string.tg_from_time), range.start, modifier) { set(range.copy(start = it)) }
                    }, end = { modifier ->
                        CatalogTimeButton(stringResource(R.string.tg_until_time), range.end, modifier, endOfDay = true) { set(range.copy(end = it)) }
                    })
                    TextButton(onClick = { update(day, ranges.filterIndexed { position, _ -> position != index }) }) {
                        Text(stringResource(R.string.tg_remove_time_range))
                    }
                }
                val start = ((9 * 60 until 1440 step 30) + (0 until 9 * 60 step 30)).firstOrNull { minute ->
                    ranges.none { minute < it.end && minute + 30 > it.start }
                }
                if (ranges.size < 12 && start != null) OutlinedButton(onClick = {
                    update(day, ranges + HoursWindow(start, start + 30))
                }) { Text(stringResource(R.string.tg_add_time_range)) }
                if (ranges.isNotEmpty()) TextButton(onClick = { copyDay = day.name }) {
                    Text(stringResource(R.string.tg_copy_hours))
                }
            }
        }
    }
    copyDay?.let { name ->
        val source = DayOfWeek.valueOf(name)
        var selected by remember(name) { mutableStateOf(emptySet<String>()) }
        AlertDialog(onDismissRequest = { copyDay = null },
            title = { Text(stringResource(R.string.tg_copy_hours)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(CatalogGap)) {
                    Text(stringResource(R.string.tg_copy_hours_replace))
                    MultiChoiceChips(days.filter { it != source }.map {
                        it.name to it.getDisplayName(java.time.format.TextStyle.FULL, locale)
                    }, selected) { item, enabled -> selected = if (enabled) selected + item else selected - item }
                }
            },
            confirmButton = {
                TextButton(enabled = selected.isNotEmpty(), onClick = {
                    change(ArrayList(hours).apply {
                        selected.forEach { set(DayOfWeek.valueOf(it).ordinal, hours[source.ordinal]) }
                    })
                    copyDay = null
                }) { Text(stringResource(R.string.confirm)) }
            }, dismissButton = { TextButton(onClick = { copyDay = null }) { Text(stringResource(R.string.cancel)) } })
    }
}

private val listingInputFormat = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm", Locale.ROOT)
private fun Instant.localText() = listingInputFormat.format(atZone(catalogZone))
private fun formInstant(input: String): Instant? = input.trim().asciiDigits().takeIf(String::isNotEmpty)?.let {
    LocalDateTime.parse(it.replace(' ', 'T')).toInstant(catalogZone)
}
internal fun clockMinutes(value: Int): String = "%02d:%02d".format(Locale.ROOT, value / 60, value % 60)
internal fun parseClock(value: String): Int {
    val normalized = value.trim().asciiDigits()
    if (normalized == "24:00" || normalized == "24") return minutesPerDay
    val time = if (':' in normalized) LocalTime.parse(normalized.padStart(5, '0')) else LocalTime.of(normalized.toInt(), 0)
    require(time.second == 0 && time.nano == 0)
    return time.hour * 60 + time.minute
}
private fun MapPin.coordinateText() = "$latitudeText, $longitudeText"

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MapPicker(initial: MapPin?, demo: Boolean, load: suspend (MapPin) -> ImageBitmap?, select: (MapPin) -> Unit) {
    var lat by rememberSaveable { mutableDoubleStateOf(initial?.latitude ?: 33.5138) }
    var lon by rememberSaveable { mutableDoubleStateOf(initial?.longitude ?: 36.2765) }
    var centerLat by rememberSaveable { mutableDoubleStateOf(lat) }
    var centerLon by rememberSaveable { mutableDoubleStateOf(lon) }
    val pin = MapPin(lat, lon)
    val center = MapPin(centerLat, centerLon)
    fun move(value: MapPin) { lat = value.latitude; lon = value.longitude }
    fun pan(value: MapPin) { centerLat = value.latitude; centerLon = value.longitude }
    var frame by remember { mutableStateOf<Pair<MapPin, ImageBitmap>?>(null) }
    var failure by remember { mutableStateOf(false) }
    var request by remember { mutableIntStateOf(0) }
    val mapDescription = stringResource(R.string.tg_pick_map)
    LaunchedEffect(center, request) {
        failure = false
        if (!demo) try {
            val image = load(center)
            if (image == null) failure = true else frame = center to image
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failure = true
        }
    }
    val currentFrame = frame
    val viewport = MapViewport.around(currentFrame?.first ?: center)
    Surface(Modifier.fillMaxWidth().aspectRatio(2f), color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.medium) {
        Box(Modifier.fillMaxSize().pointerInput(viewport, demo, currentFrame != null) {
            if (demo || currentFrame != null) detectTapGestures { point ->
                move(viewport.pin(point.x.toDouble() / size.width, point.y.toDouble() / size.height))
            }
        }) {
            if (demo) {
                SampleMap(mapDescription)
                MapMarker(pin, viewport)
            } else if (currentFrame != null) {
                Image(currentFrame.second, mapDescription, Modifier.fillMaxSize(), colorFilter = mapTileTint())
                MapMarker(pin, viewport)
                Surface(Modifier.align(Alignment.BottomEnd), color = MaterialTheme.colorScheme.surface) {
                    Text(stringResource(R.string.map_credits_osm), Modifier.padding(4.dp), style = MaterialTheme.typography.labelSmall)
                }
                if (!failure && currentFrame.first != center)
                    CircularProgressIndicator(Modifier.align(Alignment.TopEnd).padding(8.dp).size(24.dp))
            } else if (!failure) CircularProgressIndicator(Modifier.align(Alignment.Center))
        }
    }
    if (demo) Text(stringResource(R.string.tg_map_sample), style = MaterialTheme.typography.labelSmall)
    if (failure) InlineBanner(stringResource(R.string.tg_map_unavailable), Tone.Warning,
        actionLabel = stringResource(R.string.tg_map_retry), onAction = { failure = false; request++ })
    val controls = MapViewport.around(center)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((key, offset) in listOf(R.string.tg_map_north to (0.5 to -0.5), R.string.tg_map_south to (0.5 to 1.5),
            R.string.tg_map_west to (-0.5 to 0.5), R.string.tg_map_east to (1.5 to 0.5))) {
            TextButton(onClick = { pan(controls.pin(offset.first, offset.second)) }) { Text(stringResource(key)) }
        }
    }
    Text(technicalText(pin.coordinateText()))
    Button(onClick = { select(pin) }) { Text(stringResource(R.string.tg_use_pin)) }
}
