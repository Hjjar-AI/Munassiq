package org.munassiq.app.telegram

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import org.munassiq.app.R
import org.munassiq.app.imports.CatalogImportName
import org.munassiq.app.imports.similarCatalogImportNames
import org.munassiq.app.ui.*
import java.time.LocalDateTime
import java.util.UUID

@Composable
internal fun TelegramListingEditor(
    listing: Listing?, newKind: ListingKind, duplicate: Boolean, sourceId: String?, categories: List<Category>, busy: Boolean,
    canSave: Boolean, places: List<String>,
    map: suspend (MapPin, Int) -> ImageBitmap?, demo: Boolean, onDirty: (Boolean) -> Unit, onSave: (Listing) -> Unit,
    duplicateNames: List<String> = emptyList()
) {
    val source = remember { listing }
    val form = rememberSaveable(saver = ListingForm.Saver) {
        val original = when {
            source == null -> Listing(kind = newKind)
            duplicate -> source.copy(id = UUID.randomUUID().toString())
            else -> source
        }
        ListingForm(original, preserveDuration = duplicate)
    }
    val kind = form.original.kind
    if (sourceId != null && form.original.title.isBlank()) {
        TelegramPane { InlineBanner(stringResource(R.string.tg_edit_restore_unavailable), Tone.Warning) }
        return
    }
    var showMap by rememberSaveable { mutableStateOf(false) }
    var showErrors by rememberSaveable { mutableStateOf(false) }
    var choosePlace by rememberSaveable { mutableStateOf(false) }
    val error = stringResource(R.string.tg_form_invalid)
    var confirmDuplicate by rememberSaveable { mutableStateOf(false) }
    val matchingName = remember(form.title, form.original.kind, duplicateNames) {
        val name = CatalogImportName(form.original.kind.name.lowercase(java.util.Locale.ROOT), form.title)
        if (source != null && !duplicate || form.title.isBlank()) null
        else duplicateNames.firstOrNull { similarCatalogImportNames(name, name.copy(title = it)) }
    }
    if (confirmDuplicate && matchingName != null) CatalogConfirmation(
        title = stringResource(R.string.tg_similar_manual, matchingName),
        message = stringResource(R.string.tg_similar_manual_note),
        action = stringResource(R.string.tg_save_draft),
        onDismiss = { confirmDuplicate = false }
    ) {
        confirmDuplicate = false
        if (form.valid) onSave(form.candidate)
    }
    val dirty = form.dirty
    LaunchedEffect(dirty) { onDirty(dirty) }
    TelegramPane(bottom = {
        if (showErrors) Text(error, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
        ProgressButton(stringResource(R.string.tg_save_draft), onClick = {
            showErrors = !form.valid
            if (form.valid) {
                if (matchingName != null) confirmDuplicate = true else onSave(form.candidate)
            }
        }, Modifier.fillMaxWidth(), canSave, busy)
    }) {
        SectionHeader(stringResource(R.string.tg_basics))
        BoundedField(R.string.title, form.title, { form.title = it }, 160, showErrors, required = true)
        BoundedField(R.string.description, form.description, { form.description = it }, 4000, showErrors, multiline = true)
        if (categories.isNotEmpty()) {
            SectionHeader(stringResource(R.string.tg_category))
            MultiChoiceChips(categories.map { it.id to it.name }, form.categories) { id, checked -> form.choose(id, checked) }
        }
        Text(stringResource(R.string.tg_privacy_short), style = MaterialTheme.typography.bodySmall)
        SectionHeader(stringResource(R.string.tg_when))
        if (kind == ListingKind.SERVICE) ToggleRow(stringResource(R.string.tg_optional_dates), form.dated) { form.dated = it }
        if (form.dated) {
            Text(stringResource(R.string.tg_damascus), style = MaterialTheme.typography.bodySmall)
            ListingDateField(stringResource(R.string.tg_date_start), form.start, error.takeIf { showErrors && form.startInvalid }) { form.begin(it) }
            ListingDateField(stringResource(R.string.tg_date_end), form.end, error.takeIf { showErrors && form.endInvalid }) { form.end = it }
        }
        SectionHeader(stringResource(R.string.tg_place))
        BoundedField(R.string.tg_place, form.location, { form.location = it }, 300, showErrors)
        if (places.any { it.isNotBlank() }) OutlinedButton(onClick = { choosePlace = true }) {
            Text(stringResource(R.string.tg_choose_existing_place))
        }
        CatalogField(stringResource(R.string.tg_pin_input), form.pin, { form.pin = it }, ltr = true,
            keyboard = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
            supporting = stringResource(R.string.tg_map_link_formats),
            error = stringResource(R.string.tg_map_coordinates_invalid).takeIf { showErrors && form.mapPin.isFailure })
        OutlinedButton(onClick = { showMap = !showMap }) {
            Text(stringResource(if (showMap) R.string.close else R.string.tg_pick_map))
        }
        if (showMap) MapPicker(form.mapPin.getOrNull(), demo, map) { form.pin = it.coordinateText(); showMap = false }
        SectionHeader(stringResource(R.string.tg_contacts))
        Text(stringResource(R.string.tg_contact_permission), style = MaterialTheme.typography.bodySmall)
        CatalogField(stringResource(R.string.tg_contacts_hint), form.contacts, { form.contacts = it }, singleLine = false, ltr = true,
            keyboard = KeyboardOptions(imeAction = ImeAction.Default), minLines = 2,
            error = stringResource(R.string.tg_invalid_contact).takeIf { showErrors && form.contactsInvalid })
        if (kind == ListingKind.SERVICE) ServiceFields(form, showErrors, error) else EventFields(form, showErrors, error)
    }
    if (choosePlace) CatalogPlaces(places, { choosePlace = false }) {
        form.location = it
        choosePlace = false
    }
}

@Composable
private fun ServiceFields(form: ListingForm, showErrors: Boolean, error: String) {
    SectionHeader(stringResource(R.string.tg_service_details))
    TelegramChoice(stringResource(R.string.tg_service_type), listOf("" to stringResource(R.string.tg_optional)) +
        ServiceType.entries.map { it.name to stringResource(it.labelId()) }, form.serviceType) { form.serviceType = it }
    BoundedField(R.string.tg_service_note, form.serviceNote, { form.serviceNote = it }, 100, showErrors)
    ToggleRow(stringResource(R.string.tg_service_hours), form.hasHours) { form.hasHours = it }
    if (form.hasHours) {
        ZonePicker(stringResource(R.string.tg_hours_timezone), form.zone) { form.zone = it }
        Text(stringResource(R.string.tg_overnight_hours_hint), style = MaterialTheme.typography.bodySmall)
        WeeklyHoursEditor(form.hours, endOfDay = true) { form.hours = it }
        if (showErrors && form.hoursInvalid) Text(stringResource(R.string.tg_invalid_service_hours), color = MaterialTheme.colorScheme.error)
    }
    CatalogField(stringResource(R.string.tg_price), form.price, { form.price = it }, ltr = true,
        keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal), error = error.takeIf { showErrors && form.priceInvalid })
    CatalogField(stringResource(R.string.tg_currency), form.currency, { form.currency = it }, ltr = true, example = "SYP, USD, EUR",
        keyboard = KeyboardOptions(keyboardType = KeyboardType.Ascii), error = error.takeIf { showErrors && form.currencyInvalid })
}

@Composable
private fun EventFields(form: ListingForm, showErrors: Boolean, error: String) {
    @Composable
    fun link(caption: Int, value: String, change: (String) -> Unit) = CatalogField(stringResource(caption), value, change, ltr = true,
        error = error.takeIf { showErrors && value.isNotBlank() && !validHttps(value.trim()) },
        keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done))
    SectionHeader(stringResource(R.string.tg_event_details))
    BoundedField(R.string.tg_speaker, form.speaker, { form.speaker = it }, 160, showErrors)
    BoundedField(R.string.tg_topic, form.topic, { form.topic = it }, 160, showErrors)
    link(R.string.tg_online_link, form.online) { form.online = it }
    link(R.string.tg_registration_link, form.registration) { form.registration = it }
    link(R.string.tg_pdf_link, form.pdf) { form.pdf = it }
}

/** Says which of the two is wrong: nothing typed yet, or too much. */
@Composable
private fun BoundedField(caption: Int, value: String, edit: (String) -> Unit, max: Int, showErrors: Boolean,
                         required: Boolean = false, multiline: Boolean = false) {
    CatalogField(stringResource(caption), value, edit, singleLine = !multiline,
        minLines = if (multiline) 3 else 1, keyboard = KeyboardOptions(imeAction = if (multiline) ImeAction.Default else ImeAction.Next),
        error = when {
            !showErrors -> null
            required && value.isBlank() -> stringResource(R.string.fill_in, stringResource(caption))
            value.length > max -> stringResource(R.string.tg_too_long, max)
            else -> null
        },
        supporting = if (value.length >= max * 4 / 5) "${value.length} / $max" else null)
}

@Composable
private fun ListingDateField(caption: String, value: String, error: String?, change: (String) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val context = LocalContext.current
    val date = runCatching { formInstant(value)?.atZone(catalogZone)?.toLocalDateTime() }.getOrNull()
    CatalogDateTimeField(caption, value, date ?: LocalDateTime.now(catalogZone),
        date?.let { catalogDateTime(it, locale, uses24HourClock(context)) } ?: value, "2026-12-20 18:30",
        error = error, onManual = change, onPick = { change(it.format(listingInputFormat)) })
}

/** Places already used in this catalog, available offline. */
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
    SearchSheet(stringResource(R.string.tg_choose_existing_place), search, { search = it }, close) {
        if (matching.isEmpty()) item { Text(stringResource(R.string.tg_no_places)) }
        items(matching, key = { it }) { place -> ActionRow(Glyph.MAP, place) { select(place) } }
    }
}
