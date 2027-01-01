package org.munassiq.app.telegram

import org.junit.Assert.*
import org.junit.Test
import org.munassiq.app.imports.CatalogImportName
import org.munassiq.app.imports.readCatalogCsv
import org.munassiq.app.imports.readCatalogMarkdown
import org.munassiq.app.imports.similarCatalogImportNames
import java.time.Instant

class CatalogImportTest {
    @Test
    fun csvReadsQuotedFieldsAndKeepsSourceLineNumbers() {
        val rows = readCatalogCsv("\uFEFFkind,title,description\r\nservice,\"Clinic, west\",\"First\r\nSecond \"\"quoted\"\"\"\r\nservice,Office,")
        assertEquals("Clinic, west", rows[0].title)
        assertEquals("First\nSecond \"quoted\"", rows[0].description)
        assertEquals(listOf(2, 4), rows.map { it.number })
        assertThrows(IllegalArgumentException::class.java) { readCatalogCsv("kind,title\nservice,\"Unclosed") }
    }

    @Test
    fun markdownReadsEventAndServiceAndPreservesADamascusTimeAndSource() {
        val rows = readCatalogMarkdown(
            """
            # Listings
            ## Event
            - title: Community workshop
            - starts_at: 2027-01-20 14:00
            - ends_at: 2027-01-20T15:00:00+03:00
            - source_url: https://example.org/workshop
            ## Service
            - title: مركز أمل
            - service_type: center
            """.trimIndent()
        )
        assertEquals(listOf("event", "service"), rows.map { it.kind })
        assertEquals(Instant.parse("2027-01-20T11:00:00Z"), rows.first().startsAt)
        assertEquals("https://example.org/workshop", rows.first().description)
        assertTrue(rows.all { it.problems().isEmpty() })
    }

    @Test
    fun markdownRejectsMistypedColumnsAndInvalidFieldsCanBeCorrected() {
        assertThrows(IllegalArgumentException::class.java) {
            readCatalogMarkdown("## Event\n- name: Unrecognized column")
        }
        val row = readCatalogMarkdown("## Event\n- title: Talk\n- latitude: 99")[0]
        assertEquals(setOf("starts_at", "latitude", "longitude"), row.problems().toSet())
    }

    @Test
    fun similarNamesNormalizeArabicAndCompareOnlyWithinTheSameKind() {
        assertTrue(similarCatalogImportNames(CatalogImportName("service", "مَرْكَز أَمَل"), CatalogImportName("service", "مركز امل")))
        assertTrue(similarCatalogImportNames(CatalogImportName("event", "Community workshop"), CatalogImportName("event", "Community workshops")))
        assertFalse(similarCatalogImportNames(CatalogImportName("event", "Community workshop"), CatalogImportName("service", "Community workshop")))
        assertFalse(similarCatalogImportNames(CatalogImportName("event", "Community workshop"), CatalogImportName("event", "Museum tour")))
    }
}
