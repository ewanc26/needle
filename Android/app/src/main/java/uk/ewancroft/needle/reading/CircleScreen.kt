package uk.ewancroft.needle.reading

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import uk.ewancroft.needle.R
import uk.ewancroft.needle.shared.space.PostRow
import uk.ewancroft.needle.shared.space.postRows

@Composable
fun CircleScreen(model: CircleViewModel, listState: LazyListState, contentPadding: PaddingValues) {
    val snapshot = model.snapshot
    val posts = remember(snapshot) { snapshot?.postRows().orEmpty() }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.read_only_note), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = model.handle,
                    onValueChange = { model.handle = it },
                    label = { Text(stringResource(R.string.circle_handle)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Go,
                    ),
                    keyboardActions = KeyboardActions(onGo = { model.open() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = model::open, enabled = !model.loading) {
                    Text(stringResource(R.string.open_circle))
                }
                if (model.loading) {
                    Text(stringResource(R.string.loading))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                model.error?.let {
                    Text(stringResource(R.string.read_failed, it), color = MaterialTheme.colorScheme.error)
                }
            }
        }
        if (snapshot != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        snapshot.info.name ?: model.handle,
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    snapshot.info.description?.let { Text(it) }
                    if (snapshot.unreadableWriters.isNotEmpty()) {
                        val missing = snapshot.unreadableWriters.size
                        Text(pluralStringResource(R.plurals.unreadable, missing, missing))
                    }
                    if (snapshot.truncated) Text(stringResource(R.string.truncated))
                    if (posts.isEmpty()) Text(stringResource(R.string.no_posts))
                }
            }
        }
        items(posts, key = { it.uri }) { post ->
            PostSummary(post, Modifier.clickable { model.openPost = post.uri })
            HorizontalDivider()
        }
    }
}

@Composable
fun PostSummary(post: PostRow, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (post.labels.isNotEmpty()) {
            Text(
                stringResource(R.string.marked, post.labels.joinToString()),
                style = MaterialTheme.typography.labelMedium,
            )
        }
        Text(post.title, style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(
                R.string.post_meta,
                post.author,
                pluralStringResource(R.plurals.points, post.score, post.score),
                pluralStringResource(R.plurals.comments, post.commentCount, post.commentCount),
            ),
            style = MaterialTheme.typography.bodySmall,
        )
        if (post.imageCount > 0) {
            Text(
                pluralStringResource(R.plurals.images_not_shown, post.imageCount, post.imageCount),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (post.hasUnsupportedEmbed) {
            Text(stringResource(R.string.attachment_not_shown), style = MaterialTheme.typography.bodySmall)
        }
    }
}
