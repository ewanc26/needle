package uk.ewancroft.needle.reading

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import uk.ewancroft.needle.R
import uk.ewancroft.needle.shared.CommentSort
import uk.ewancroft.needle.shared.space.CircleSnapshot
import uk.ewancroft.needle.shared.space.ThreadRow
import uk.ewancroft.needle.shared.space.postRows
import uk.ewancroft.needle.shared.space.threadRows

/** Indentation stops here so that deep replies stay readable. */
private const val MAX_INDENT = 6

@Composable
fun ThreadScreen(
    snapshot: CircleSnapshot,
    postUri: String,
    onBack: () -> Unit,
    contentPadding: PaddingValues,
) {
    val post = remember(snapshot, postUri) { snapshot.postRows().firstOrNull { it.uri == postUri } }
    val comments = remember(snapshot, postUri) { snapshot.threadRows(postUri, CommentSort.TOP) }
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { TextButton(onClick = onBack) { Text(stringResource(R.string.back)) } }
        if (post != null) {
            item {
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PostSummary(post)
                        if (post.text.isNotEmpty()) Text(post.text)
                        post.linkUri?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                }
                HorizontalDivider(Modifier.padding(top = 12.dp))
            }
        }
        if (comments.isEmpty()) item { Text(stringResource(R.string.no_comments)) }
        items(comments, key = { it.uri }) { CommentRow(it) }
    }
}

@Composable
private fun CommentRow(row: ThreadRow) {
    val indent = (minOf(row.depth, MAX_INDENT) - 1) * 16
    Column(
        Modifier.fillMaxWidth().padding(start = indent.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val author = row.author
        if (author == null) {
            Text(stringResource(R.string.removed_comment), style = MaterialTheme.typography.bodySmall)
            return@Column
        }
        Text(
            stringResource(
                R.string.comment_meta,
                author,
                pluralStringResource(R.plurals.points, row.score, row.score),
            ),
            style = MaterialTheme.typography.labelMedium,
        )
        if (row.labels.isNotEmpty()) {
            Text(stringResource(R.string.marked, row.labels.joinToString()))
        }
        row.text?.takeIf { it.isNotEmpty() }?.let { Text(it) }
        if (row.imageCount > 0) {
            Text(
                pluralStringResource(R.plurals.images_not_shown, row.imageCount, row.imageCount),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
