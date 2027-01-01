package org.munassiq.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import org.munassiq.app.R
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItemColors
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CatalogHeader(
    title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}
) {
    val back = stringResource(R.string.back)
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            if (onBack != null) IconButton(onClick = onBack, modifier = Modifier.semantics { contentDescription = back }) {
                AppGlyph(Glyph.BACK, Modifier.size(24.dp))
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    )
}

@Composable
internal fun CatalogYouAction(onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick) {
        AppGlyph(Glyph.USER, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.you_tab))
    }
}

/** The default pill almost matches the bar in light mode (1.06:1), so the selected tab takes the primary colour. */
@Composable
internal fun catalogTabColors(): NavigationBarItemColors = NavigationBarItemDefaults.colors(
    selectedIconColor = MaterialTheme.colorScheme.onPrimary, selectedTextColor = MaterialTheme.colorScheme.onSurface,
    indicatorColor = MaterialTheme.colorScheme.primary, unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
)

/** Rounded list/detail card. Pass [onClick] to make the whole card tappable. */
@Composable
fun CatalogCard(
    modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, contentPadding: PaddingValues = PaddingValues(CatalogGutter),
    contentSpacing: Dp = CatalogGap, content: @Composable () -> Unit
) {
    val shape = MaterialTheme.shapes.large
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    val elevation = CardDefaults.cardElevation(defaultElevation = if (onClick == null) 0.dp else 1.dp)
    val border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    val body: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
        Column(Modifier.padding(contentPadding), verticalArrangement = Arrangement.spacedBy(contentSpacing)) { content() }
    }
    if (onClick == null) Card(modifier.fillMaxWidth(), shape = shape, colors = colors, elevation = elevation, border = border, content = body)
    else Card(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = shape, colors = colors, elevation = elevation, border = border, content = body)
}

@Composable
internal fun CatalogListingCard(onClick: (() -> Unit)?, content: @Composable () -> Unit) {
    CatalogCard(onClick = onClick, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        contentSpacing = 4.dp, content = content)
}

/** Tonal title card at the top of detail screens; [extra] can hold pills or other metadata. */
@Composable
fun CatalogDetailTitle(
    glyph: Glyph, title: String, titleAction: (@Composable () -> Unit)? = null,
    extra: @Composable () -> Unit = {}
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), shape = MaterialTheme.shapes.extraLarge) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surface) {
                    AppGlyph(glyph, Modifier.padding(7.dp).size(20.dp), MaterialTheme.colorScheme.primary)
                }
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer)
                titleAction?.invoke()
            }
            extra()
        }
    }
}

@Composable
internal fun CatalogThemeChoices(preference: String?, onSelect: (String) -> Unit) {
    val choices = CatalogThemeMode.entries.map { it.preference to stringResource(it.label) }
    ChoiceChips(choices, CatalogThemeMode.fromPreference(preference).preference, onSelect = onSelect)
}

@Composable
internal fun ListingCategoryLabels(categories: List<String>) {
    if (categories.isNotEmpty()) Text(categories.joinToString(" · "), style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun CatalogSearch(query: String, modifier: Modifier = Modifier, onSearch: (() -> Unit)? = null, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    val clear = stringResource(R.string.clear_search)
    val search = stringResource(R.string.search)
    val trailing: (@Composable () -> Unit)? = if (query.isNotEmpty()) ({
        IconButton(onClick = { onChange("") }, modifier = Modifier.semantics { contentDescription = clear }) {
            AppGlyph(Glyph.CLOSE, Modifier.size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }) else null
    OutlinedTextField(query, onChange, placeholder = { Text(search) }, modifier = modifier.fillMaxWidth().semantics { contentDescription = search },
        shape = MaterialTheme.shapes.extraLarge, singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); onSearch?.invoke() }),
        leadingIcon = { AppGlyph(Glyph.SEARCH, Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant) },
        trailingIcon = trailing,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface))
}

@Composable
fun CatalogField(
    caption: String, value: String, onChange: (String) -> Unit, singleLine: Boolean = true,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    transformation: VisualTransformation = VisualTransformation.None,
    ltr: Boolean = false,
    error: String? = null,
    supporting: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    minLines: Int = 1,
    example: String? = null
) {
    val hint = error ?: supporting
    val supportingText: (@Composable () -> Unit)? = if (hint == null) null else ({ Text(hint) })
    val placeholder: (@Composable () -> Unit)? = if (example == null) null else ({ Text(example) })
    OutlinedTextField(value, onChange, label = { Text(caption) }, modifier = Modifier.fillMaxWidth(),
        singleLine = singleLine, minLines = minLines, keyboardOptions = keyboard,
        visualTransformation = transformation, isError = error != null,
        textStyle = MaterialTheme.typography.bodyLarge.let { if (ltr) it.copy(textDirection = TextDirection.Ltr) else it },
        placeholder = placeholder,
        supportingText = supportingText, trailingIcon = trailing)
}


@Composable
internal fun CatalogContent(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = CatalogWidth).fillMaxWidth()) { content() }
    }
}

internal fun technicalText(value: String): String = "\u2066$value\u2069"


@Composable
internal fun mapTileTint(): ColorFilter? = if (LocalCatalogDark.current) {
    ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
        0.72f, 0f, 0f, 0f, 0f,
        0f, 0.72f, 0f, 0f, 0f,
        0f, 0f, 0.72f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    )))
} else null
