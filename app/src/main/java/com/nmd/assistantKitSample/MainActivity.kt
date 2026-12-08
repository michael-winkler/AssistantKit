package com.nmd.assistantKitSample

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nmd.assistantkit.ui.AssistantScreen
import com.nmd.assistantkit.ui.AssistantTheme

/**
 * The demo: a start page, the assistant, and the screens the assistant can open. Navigation is a
 * plain state here; a real app hands `onOpenRoute` to its own navigation.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            // A host with its own MaterialTheme wraps the screen in that; the library's fallback
            // theme is used here to show what a host gets without one.
            AssistantTheme {
                SampleNavigation()
            }
        }
    }
}

private enum class Page { HOME, ASSISTANT, ROUTE }

@Composable
private fun SampleNavigation() {
    var page by rememberSaveable { mutableStateOf(Page.HOME) }
    var route by rememberSaveable { mutableStateOf(SampleRoute.NOTES) }

    when (page) {
        Page.HOME -> HomePage(onOpenAssistant = { page = Page.ASSISTANT })

        Page.ASSISTANT -> AssistantScreen(
            onBack = { page = Page.HOME },
            onOpenRoute = { target ->
                (target as? SampleRoute)?.let {
                    route = it
                    page = Page.ROUTE
                }
            }
        )

        Page.ROUTE -> {
            BackHandler { page = Page.ASSISTANT }
            RoutePage(route = route, onBack = { page = Page.ASSISTANT })
        }
    }
}

@Composable
private fun HomePage(onOpenAssistant: () -> Unit) {
    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.home_title)) }) }) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically)
        ) {
            Text(text = stringResource(R.string.home_text), modifier = Modifier.widthIn(max = 480.dp))
            Button(onClick = onOpenAssistant) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null)
                Text(stringResource(R.string.home_open_assistant), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun RoutePage(route: SampleRoute, onBack: () -> Unit) {
    val title = stringResource(route.titleRes)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { padding ->
        Text(
            text = stringResource(R.string.screen_placeholder, title),
            modifier = Modifier
                .padding(padding)
                .padding(24.dp)
        )
    }
}