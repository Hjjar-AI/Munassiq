package org.munassiq.app.telegram

import org.junit.Assert.*
import org.junit.Test
import org.munassiq.app.imports.readCatalogWorkbook
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CatalogWorkbookTest {
    @Test
    fun workbookAcceptsInlineAndSharedTextCells() {
        val rows = readCatalogWorkbook(workbook("""
            <sheetData>
                <row r="1">
                    <c r="A1" t="inlineStr"><is><t>kind</t></is></c>
                    <c r="B1" t="s"><v>0</v></c>
                    <c r="C1" t="inlineStr"><is><t>location</t></is></c>
                </row>
                <row r="3">
                    <c r="A3" t="inlineStr"><is><t>service</t></is></c>
                    <c r="B3" t="s"><v>1</v></c>
                    <c r="C3" t="inlineStr"><is><t>Damascus</t></is></c>
                </row>
            </sheetData>
        """))
        assertEquals(3, rows.single().number)
        assertEquals("مركز أمل", rows.single().title)
        assertEquals("Damascus", rows.single()["location"])
    }

    @Test
    fun workbookRejectsFormulasInsteadOfImportingCachedResults() {
        assertThrows(IllegalArgumentException::class.java) {
            readCatalogWorkbook(workbook("""
                <sheetData><row r="1"><c r="A1"><f>1+2</f><v>3</v></c></row></sheetData>
            """))
        }
    }

    private fun workbook(sheet: String): ByteArray = ByteArrayOutputStream().apply {
        ZipOutputStream(this).use { zip ->
            for ((path, xml) in mapOf(
                "xl/worksheets/sheet1.xml" to "<worksheet>${sheet.trim()}</worksheet>",
                "xl/sharedStrings.xml" to "<sst><si><t>title</t></si><si><t>مركز أمل</t></si></sst>"
            )) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(xml.toByteArray())
                zip.closeEntry()
            }
        }
    }.toByteArray()
}
