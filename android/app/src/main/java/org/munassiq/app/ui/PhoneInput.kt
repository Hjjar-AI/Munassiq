package org.munassiq.app.ui

internal fun normalizeCatalogPhone(value: String) = buildString {
    for (character in value) {
        val digit = Character.digit(character, 10)
        when {
            digit >= 0 -> append(digit.digitToChar())
            character in "()٬" -> Unit
            character == '−' -> append('-')
            else -> append(character)
        }
    }
}.trim()
