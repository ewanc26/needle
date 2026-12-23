package uk.ewancroft.redthat

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import uk.ewancroft.redthat.shared.RedthatOAuth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val colours = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme = colours) { PlaceholderScreen() }
        }
    }
}

@Composable
private fun PlaceholderScreen() {
    Scaffold { insets ->
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(insets)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.not_built_title), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.not_built_body))
            Text(stringResource(R.string.scopes_heading), style = MaterialTheme.typography.titleMedium)
            RedthatOAuth.scopes.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
