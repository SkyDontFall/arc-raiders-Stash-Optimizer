package app.stashopt.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * iOS-style inset grouped list: one rounded (12dp, clipped) group of rows with hairline dividers
 * inset to the text, a small caps header above and an optional footnote below. On OLED Black and
 * High contrast the group gets a hairline border instead of a fill, as AppCard does.
 */
class InsetScope internal constructor() {
    internal val rows = ArrayList<Pair<Dp, @Composable () -> Unit>>()
    /** One row. [inset] = where its divider starts: 16dp for text rows, 56dp for rows with an icon. */
    fun row(inset: Dp = 16.dp, content: @Composable () -> Unit) { rows += inset to content }
}

val InsetShape = RoundedCornerShape(12.dp)

@Composable
fun InsetGroup(modifier: Modifier = Modifier, header: String? = null, footer: String? = null, build: InsetScope.() -> Unit) {
    val rows = InsetScope().apply(build).rows
    Column(modifier.fillMaxWidth()) {
        if (header != null) GroupHeader(header)
        if (rows.isNotEmpty()) InsetSurface {
            rows.forEachIndexed { i, (_, content) ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = rows[i].first), thickness = 0.5.dp, color = LocalLook.current.hairline)
                content()
            }
        }
        if (footer != null) GroupFooter(footer)
    }
}

/** The group's rounded background alone, for content that isn't a list of rows. */
@Composable
fun InsetSurface(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val look = LocalLook.current
    val base = modifier.fillMaxWidth().clip(InsetShape)
    Column(if (look.cardBorder) base.border(BorderStroke(0.5.dp, look.hairline), InsetShape) else base.background(MaterialTheme.colorScheme.surfaceContainer), content = content)
}

@Composable
fun GroupHeader(text: String, modifier: Modifier = Modifier) =
    Text(text.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 6.dp))

@Composable
fun GroupFooter(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp))

/**
 * A row in an inset group: optional icon, title and subtitle, a value on the right, and a chevron
 * when it opens something. At least 44dp tall.
 */
@Composable
fun InsetRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    value: String? = null,
    chevron: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    destructive: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val m = Modifier.fillMaxWidth().heightIn(min = 44.dp).let { if (onClick != null) it.clickable(onClick = onClick) else it }
    Row(m.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(24.dp), tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (value != null) Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
        trailing?.invoke()
        if (chevron) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.padding(start = 4.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Divider inset for a row with a 24dp icon: 16 + 24 + 16. */
val IconInset = 56.dp

// ---- Collapsible sections (item 10) ----

/** Whether section [key] is open, remembered per phone in UiPrefs; [default] until the user taps it. */
@Composable
fun rememberSectionOpen(key: String, default: Boolean = true): Pair<Boolean, () -> Unit> {
    val prefs = UiPrefs.get(LocalContext.current)
    val map by prefs.sections.collectAsState()
    val open = map[key] ?: default
    return open to { prefs.setSection(key, !open) }
}

/**
 * A section header that folds its section: title, a count on the right and a chevron that turns.
 * The whole row is the tap target (at least 44dp). Used directly in lazy lists.
 */
@Composable
fun CollapsibleHeader(title: String, count: String?, open: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, large: Boolean = true) {
    val turn by animateFloatAsState(if (open) 0f else -90f, label = "chevron")
    Row(
        modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(role = Role.Button, onClick = onToggle)
            .semantics { contentDescription = title; stateDescription = if (open) "Expanded" else "Collapsed" }
            .padding(top = if (large) 12.dp else 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (large) Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        else Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f).padding(start = 16.dp))
        if (count != null) Text(count, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 4.dp))
        Icon(Icons.Filled.ExpandMore, null, Modifier.rotate(turn), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A collapsible section in a scrolling Column: header plus content that expands and collapses smoothly. */
@Composable
fun CollapsibleSection(key: String, title: String, count: String? = null, default: Boolean = true, large: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    val (open, toggle) = rememberSectionOpen(key, default)
    Column(Modifier.fillMaxWidth()) {
        CollapsibleHeader(title, count, open, toggle, large = large)
        AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(content = content)
        }
    }
}

/** First [limit] rows of a long open section, then "Show all N". */
const val SHOW_FIRST = 8

@Composable
fun ShowAllRow(total: Int, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(onClick = onClick).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Show all $total", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
        Icon(Icons.Filled.ExpandMore, null, tint = MaterialTheme.colorScheme.primary)
    }
}

/** Open/closed state of every collapsible section on a screen (remembered), plus "Show all" taps (this visit only). */
class Sections internal constructor(private val map: Map<String, Boolean>, private val prefs: UiPrefs, private val expanded: androidx.compose.runtime.snapshots.SnapshotStateMap<String, Boolean>) {
    fun open(key: String, default: Boolean = true) = map[key] ?: default
    fun toggle(key: String, default: Boolean = true) = prefs.setSection(key, !open(key, default))
    fun showAll(key: String) = expanded[key] == true
    fun expand(key: String) { expanded[key] = true }
}

@Composable
fun rememberSections(): Sections {
    val prefs = UiPrefs.get(LocalContext.current)
    val map by prefs.sections.collectAsState()
    val expanded = remember { mutableStateMapOf<String, Boolean>() }
    return Sections(map, prefs, expanded)
}

/**
 * A collapsible section in a lazy list: a sticky header (title, count, chevron), then its rows;
 * long sections show their first rows and "Show all N". Rows fade and slide in and out.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun <T> androidx.compose.foundation.lazy.LazyListScope.section(
    sx: Sections, key: String, title: String, list: List<T>, default: Boolean = true, count: String? = list.size.toString(),
    itemKey: (T) -> Any, row: @Composable androidx.compose.foundation.lazy.LazyItemScope.(T) -> Unit,
) {
    val open = sx.open(key, default)
    stickyHeader(key = "h_$key") {
        CollapsibleHeader(title, count, open, { sx.toggle(key, default) }, Modifier.background(MaterialTheme.colorScheme.background))
    }
    if (!open) return
    val shown = if (sx.showAll(key) || list.size <= SHOW_FIRST + 2) list else list.take(SHOW_FIRST)
    items(shown.size, key = { itemKey(shown[it]) }) { i -> Box(Modifier.animateItem()) { row(shown[i]) } }
    if (shown.size < list.size) item(key = "more_$key") { ShowAllRow(list.size) { sx.expand(key) } }
}
