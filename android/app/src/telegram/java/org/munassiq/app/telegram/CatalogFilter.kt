package org.munassiq.app.telegram

import java.text.Collator
import java.time.Instant
import java.util.Locale

/** What the reader is looking for. These rules know nothing about the screen, so they can be tested on their own. */
internal data class CatalogFilter(
    val query: String = "", val period: String = "all", val category: String = "",
    val hasMap: Boolean = false, val savedOnly: Boolean = false, val city: String = "", val openNow: Boolean = false,
    val serviceType: ServiceType? = null
) {
    val cityKey = locationWords(city)
    /** How many controls inside the filter sheet are in use. */
    val count: Int get() = listOf(period != "all", category.isNotBlank(), hasMap, savedOnly, cityKey.isNotEmpty(), openNow, serviceType != null).count { it }
}

private val locationSeparators = Regex("[^\\p{L}\\p{N}]+")
private fun locationWords(value: String): String = catalogSearchKey(value).replace(locationSeparators, " ").trim()

private val byTitle: Comparator<Listing>
    get() {
        val collator = Collator.getInstance(Locale.forLanguageTag("ar"))
        return Comparator<Listing> { first, second -> collator.compare(first.title, second.title).takeIf { it != 0 } ?: first.id.compareTo(second.id) }
    }

/** The published listings of one kind, with this editor's unpublished changes applied. */
internal fun currentListings(snapshot: Snapshot?, draft: Draft?, kind: ListingKind): List<Listing> {
    val all = snapshot?.listings.orEmpty().associateBy(Listing::id).toMutableMap()
    draft?.changes?.forEach { (id, value) -> if (value == null) all.remove(id) else all[id] = value }
    return all.values.filter { it.kind == kind }
}

/** Events in date order (latest first in the archive), services by title. */
internal fun matchingListings(listings: List<Listing>, filter: CatalogFilter, bookmarks: Set<String>, now: Instant, archive: Boolean, categories: List<Category> = emptyList()): List<Listing> {
    val key = catalogSearchKey(filter.query)
    val categoryNames = categories.associate { it.id to catalogSearchKey(it.name) }
    val rawPhone = filter.query.trim().asciiDigits()
    val phone = rawPhone.filter { it in '0'..'9' }.takeIf {
        it.length >= 3 && rawPhone.all { char -> char in "0123456789+()- " }
    }
    val today = now.atZone(catalogZone).toLocalDate()
    val firstDay = if (filter.period == "today") today else catalogWeekStart(today)
    val periodStart = firstDay.atStartOfDay().toInstant(catalogZone)
    val periodEnd = firstDay.plusDays(if (filter.period == "today") 1 else 7).atStartOfDay().toInstant(catalogZone)
    return listings.filter { entry ->
        val start = entry.start
        (!filter.hasMap || entry.mapPin != null) && (!filter.savedOnly || entry.id in bookmarks) &&
            (filter.category.isBlank() || filter.category in entry.categoryIds) &&
            (filter.cityKey.isEmpty() || " ${locationWords(entry.location)} ".contains(" ${filter.cityKey} ")) &&
            (filter.serviceType == null || entry.serviceType == filter.serviceType) &&
            (!filter.openNow || entry.kind == ListingKind.SERVICE && entry.hours?.isOpen(now) == true) &&
            (filter.period == "all" || start != null && start < periodEnd &&
                (entry.end?.let { it > periodStart } ?: (start >= periodStart))) &&
            (key.isEmpty() || listOf(entry.title, entry.description, entry.location, entry.speaker, entry.topic)
                .any { catalogSearchKey(it).contains(key) } ||
                entry.categoryIds.any { categoryNames[it]?.contains(key) == true } ||
                phone != null && entry.contactLinks.any { it.startsWith("tel:") && it.filter(Char::isDigit).contains(phone) })
    }.sortedWith(when {
        listings.firstOrNull()?.kind == ListingKind.SERVICE -> byTitle
        archive -> compareByDescending<Listing> { it.end ?: it.start }.then(byTitle)
        else -> compareBy<Listing> { it.start }.then(byTitle)
    })
}

internal fun isArchived(listing: Listing, archiveDelay: Int, now: Instant): Boolean =
    archiveAt(listing, archiveDelay)?.let { it <= now } == true

/** Saved listings in the order they matter: coming events by date, then services, then events that are over, latest first. */
internal fun savedOrder(listings: List<Listing>, now: Instant): List<Listing> {
    val (services, events) = listings.partition { it.kind == ListingKind.SERVICE }
    val (over, coming) = events.partition { (it.end ?: it.start)?.isAfter(now) != true }
    return coming.sortedWith(compareBy<Listing> { it.start }.then(byTitle)) + services.sortedWith(byTitle) +
        over.sortedWith(compareByDescending<Listing> { it.end ?: it.start }.then(byTitle))
}
