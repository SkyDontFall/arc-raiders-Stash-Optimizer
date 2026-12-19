package com.stashoptimizer.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.stashoptimizer.data.gamedata.MetaForgeClient
import com.stashoptimizer.ui.theme.Stash

/**
 * "Game data from MetaForge", linking to metaforge.app. MetaForge's API is free on condition of a visible credit
 * where its data appears: the Plan screen footer and Settings show this.
 */
@Composable
fun MetaForgeCredit(modifier: Modifier = Modifier) {
    val uri = LocalUriHandler.current
    Text(
        buildAnnotatedString {
            append("Game data from ")
            withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline)) { append("MetaForge") }
            append(" (metaforge.app)")
        },
        modifier
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClickLabel = "Open metaforge.app") { runCatching { uri.openUri(MetaForgeClient.CREDIT_URL) } }
            .padding(vertical = 14.dp),
        style = MaterialTheme.typography.bodySmall,
        color = Stash.colors.textMuted,
    )
}
