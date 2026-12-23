package uk.ewancroft.needle

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import uk.ewancroft.needle.reading.CircleScreen
import uk.ewancroft.needle.reading.CircleViewModel
import uk.ewancroft.needle.reading.ThreadScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val colours = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme = colours) { App() }
        }
    }
}

@Composable
private fun App(model: CircleViewModel = viewModel()) {
    Scaffold(topBar = { AlphaBanner() }) { insets ->
        val direction = LocalLayoutDirection.current
        val padding = PaddingValues(
            start = insets.calculateStartPadding(direction) + 16.dp,
            end = insets.calculateEndPadding(direction) + 16.dp,
            top = insets.calculateTopPadding() + 16.dp,
            bottom = insets.calculateBottomPadding() + 16.dp,
        )
        // Held here so that the list keeps its place while a thread is open.
        val list = rememberLazyListState()
        val snapshot = model.snapshot
        val post = model.openPost
        if (snapshot != null && post != null) {
            BackHandler { model.openPost = null }
            ThreadScreen(snapshot, post, onBack = { model.openPost = null }, contentPadding = padding)
        } else {
            CircleScreen(model, list, padding)
        }
    }
}
