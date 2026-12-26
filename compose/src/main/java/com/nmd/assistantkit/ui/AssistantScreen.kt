package com.nmd.assistantkit.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Resources
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MapsUgc
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nmd.assistantkit.R
import com.nmd.assistantkit.core.Assistant
import com.nmd.assistantkit.core.AssistantConversation
import com.nmd.assistantkit.core.AssistantDevice
import com.nmd.assistantkit.core.AssistantHistoryStore
import com.nmd.assistantkit.core.AssistantLessonStore
import com.nmd.assistantkit.core.AssistantIcon
import com.nmd.assistantkit.core.AssistantIndex
import com.nmd.assistantkit.core.AssistantLearned
import com.nmd.assistantkit.core.AssistantSpeech
import com.nmd.assistantkit.core.AssistantSpeechListener
import com.nmd.assistantkit.core.AssistantUsageStore
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.items.AssistantCapabilitiesSheet
import com.nmd.assistantkit.ui.items.AssistantDetailSheet
import com.nmd.assistantkit.ui.items.AssistantFunctionGroup
import com.nmd.assistantkit.ui.items.AssistantHelpSheet
import com.nmd.assistantkit.ui.items.AssistantHistorySheet
import com.nmd.assistantkit.ui.items.AssistantInputBar
import com.nmd.assistantkit.ui.items.AssistantLearntSheet
import com.nmd.assistantkit.ui.items.AssistantMessageItem
import com.nmd.assistantkit.ui.items.AssistantThinkingIndicator
import com.nmd.assistantkit.ui.items.AssistantVoiceOverlay
import com.nmd.assistantkit.ui.items.AssistantWelcome
import com.nmd.assistantkit.ui.models.AssistantChip
import com.nmd.assistantkit.ui.models.AssistantMessage
import com.nmd.assistantkit.ui.models.AssistantRole
import com.nmd.assistantkit.ui.models.AssistantSheet
import com.nmd.assistantkit.ui.models.AssistantSuggestion
import com.nmd.assistantkit.ui.models.AssistantUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** The margin of the conversation and the welcome pane, on both sides. */
internal val AssistantContentInset = 16.dp

/**
 * The assistant - help as a conversation.
 *
 * **What it can do.** Answer questions (from the help catalogue), open screens and carry out
 * operations the host app brings along. What exactly, is written down in one place: the host's
 * catalogue ([com.nmd.assistantkit.core.AssistantCatalogSource]).
 *
 * **The user stays here.** A booking is made in the conversation - question by question, with
 * suggestions to tap, with date and time pickers and with the search sheet for long lists. Only
 * once the work is done does the assistant offer to open the module.
 *
 * **On every device.** Understanding, asking and carrying out run from the app's minimum version,
 * without a network and without a word leaving the device. Where something is missing - speech
 * recognition, network - it is not the help that disappears but only that one way in; the
 * catalogue stays reachable from the top bar.
 *
 * **The measure of the app.** One column stands in the middle at the width of a column of the
 * app ([AssistantStyle.columnWidth]) - a telephone, a tablet upright, an open foldable. Where the app takes two columns
 * (see [isAssistantTwoColumn]) the assistant does too: the welcome pane puts the catalogue beside
 * the greeting, and the conversation, the bar and the input keep to the width of the app's page of
 * two columns. What
 * landscape also changes is the edges: navigation bar and camera cutout move to the sides, so
 * conversation, the jump button and the input row all take their horizontal insets on top of the
 * usual margin.
 *
 * **Why the lookup index is built here.** The ViewModel must not hold a Context. Titles,
 * descriptions, keywords and help texts are therefore resolved once here - by the host app, which
 * owns the resources - and handed in as plain data.
 *
 * @param onBack Back navigation.
 * @param onOpenRoute Opens a screen of the app. The value is the host's own navigation key, passed
 * back exactly as the catalogue put it in; the module never looks inside it.
 * @param onOpenHelpCatalog Opens the host's own help catalogue; `null` (a host without one) leaves
 *   the menu entry out.
 */
@Composable
fun AssistantScreen(
    onBack: () -> Unit = {},
    onOpenRoute: (Any) -> Unit = {},
    onOpenHelpCatalog: (() -> Unit)? = null,
    viewModel: AssistantViewModel = viewModel()
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val state by viewModel.state.collectAsState()

    // Clear focus when the keyboard hides.
    AssistantClearFocusOnKeyboardHide()

    // The index depends only on the resources; it is built once per language and not on every
    // recomposition - and on Dispatchers.IO, because building it may read the host's help texts and
    // resolves every title and keyword of the catalogue. On the main thread that was a
    // frozen first frame. Until it is there the welcome pane stands without its suggestions and the
    // input waits - the same state the screen has while the ViewModel is not started. Everything
    // else that asks the disk or another process comes along with it.
    val equipment by produceState<AssistantEquipment?>(null, context, resources.configuration) {
        value = withContext(Dispatchers.IO) { AssistantEquipment.of(context, resources) }
    }
    val index = equipment?.index

    LaunchedEffect(equipment) {
        equipment?.let { viewModel.start(it.index, it.canSpeak, it.history, it.usage, it.lessons) }
    }

    // The gesture and the arrow at the top left do the same thing: unwind one step, and only
    // leave the screen once there is nothing left to unwind (see `onBackRequest`). Two different
    // "back"s on one screen would be one too many.
    val goBack: () -> Unit = { if (!viewModel.onBackRequest()) onBack() }

    BackHandler(onBack = goBack)

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is AssistantEvent.Open -> onOpenRoute(event.route)
            }
        }
    }

    // Recognition runs in this process (see AssistantSpeech): no foreign dialog over the assistant,
    // the words appear while they are being said, and the waveform gets a real level to draw.
    val speech = remember(context) { AssistantSpeech.create(context) }

    DisposableEffect(speech) {
        speech?.listener = object : AssistantSpeechListener {
            override fun onLevel(level: Float) = viewModel.onVoiceLevel(level)
            override fun onPartial(text: String) = viewModel.onTranscript(text)
            override fun onResult(text: String) = viewModel.onListenDone(text)
            override fun onFailure() = viewModel.onListenFailed()
        }

        // It holds a binding to a system service - a screen that is gone has to give it back. The
        // ViewModel outlives it: told nothing, it went on "listening" after a rotation with no
        // microphone behind it.
        onDispose {
            speech?.release()
            viewModel.onListenInterrupted()
        }
    }

    // An app nobody is looking at has no business listening. What was said until then is kept.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        speech?.cancel()
        viewModel.onListenInterrupted()
    }

    val startListening = {
        viewModel.onListenStart()
        speech?.vocabulary = index?.skills.orEmpty().map { it.title }.distinct()
        speech?.start() ?: viewModel.onListenFailed()
    }

    // Asked for at the tap, not at the door: an app that wants the microphone before anything has
    // been said is an app people refuse on principle.
    val micPermission = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startListening() else viewModel.onListenDenied()
    }

    val listen = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (granted) startListening() else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    // Rolled anew on every entry, not only for every new conversation: the ViewModel outlives the
    // navigation, and without this the same pair stood there for ever after the first time -
    // exactly what a "for example" must not be.
    LaunchedEffect(Unit) { viewModel.onWelcomeShown() }

    val examples = remember(state.starters, state.exampleSeed) {
        viewModel.exampleQuestions(state.exampleSeed)
    }
    val functions = remember(state.starters) { viewModel.functionGroups() }

    AssistantContent(
        // Nothing can be understood before the index is there - a question typed into that moment
        // would be answered with "not understood".
        state = if (index == null) state.copy(isInputEnabled = false) else state,
        examples = examples,
        functions = functions,
        onBack = goBack,
        onOpenHelpCatalog = onOpenHelpCatalog,
        onRestartClick = viewModel::onRestartClick,
        onHistoryClick = viewModel::onHistoryClick,
        onCapabilitiesClick = viewModel::onCapabilitiesClick,
        onHelpClick = viewModel::onHelpClick,
        onLearntClick = viewModel::onLearntClick,
        onRecentClick = viewModel::onHistoryOpen,
        onUsualClick = viewModel::onUsualClick,
        onSelectFilter = viewModel::onFilterSelected,
        onListenCancel = {
            speech?.cancel()
            viewModel.onListenCancel()
        },
        onListenAccept = {
            viewModel.onListenClose(send = false)
            speech?.stop()
        },
        onListenSend = {
            viewModel.onListenClose(send = true)
            speech?.stop()
        },
        onListenRetry = {
            // Whatever is still standing there goes first: a second attempt that started while the
            // first was being written into the draft would mix the two.
            speech?.cancel()
            listen()
        },
        onSuggestionClick = viewModel::onSuggestionClick,
        onChipClick = viewModel::onChipClick,
        onSummaryRowClick = viewModel::onSummaryRowClick,
        onInputChange = viewModel::onInputChange,
        onCompletionClick = viewModel::onCompletionClick,
        onMessageEdit = viewModel::onMessageEdit,
        onMessageSendAgain = viewModel::onMessageSendAgain,
        onNotMeant = viewModel::onNotMeant,
        onSend = viewModel::onSend,
        onStop = viewModel::onStop,
        onSpeak = listen
    )

    // The assistant's own two panes. One value in the state rather than two flags, so that "both
    // open at once" is a state the screen cannot reach (see AssistantSheet).
    when (state.sheet) {
        AssistantSheet.HISTORY -> AssistantHistorySheet(
            conversations = state.historyFound ?: state.history,
            query = state.historyQuery,
            onSearch = viewModel::onHistorySearch,
            onEnd = viewModel::onHistoryEnd,
            onOpen = viewModel::onHistoryOpen,
            onAskAgain = viewModel::onHistoryAskAgain,
            onDelete = viewModel::onHistoryDelete,
            onClear = viewModel::onHistoryClear,
            onDismiss = viewModel::onSheetDismiss
        )

        AssistantSheet.HELP -> AssistantHelpSheet(
            onShowFunctions = viewModel::onCapabilitiesClick,
            onDismiss = viewModel::onSheetDismiss
        )

        AssistantSheet.CAPABILITIES -> AssistantCapabilitiesSheet(
            groups = remember(state.starters) { viewModel.capabilityGroups() },
            onSelect = viewModel::onSuggestionClick,
            onDismiss = viewModel::onSheetDismiss
        )

        AssistantSheet.LEARNT -> AssistantLearntSheet(
            learnt = state.learnt,
            onForget = viewModel::onLearntForget,
            onForgetAll = viewModel::onLearntForgetAll,
            onDismiss = viewModel::onSheetDismiss
        )

        null -> Unit
    }

    // What the assistant shows rather than says - the bookings of a week, a balance, a list.
    // Opened by the answer itself and closed by the user; the chip on the message opens it again.
    state.detail?.let { detail ->
        AssistantDetailSheet(
            detail = detail,
            onOpenRoute = onOpenRoute,
            onDismiss = viewModel::onDetailDismiss
        )
    }

    // The long choices - cost centres and activities - as a search sheet, just as in the form.
    state.picker?.let { options ->
        AssistantPickerSheet(
            title = state.pickerTitle?.asString().orEmpty(),
            items = options.map { option ->
                AssistantPickerItem(key = option.value, title = option.label.asString())
            },
            selectedKey = state.pickerSelected,
            onSelect = { item -> viewModel.onPickerSelect(item.key, item.title) },
            onDismiss = viewModel::onPickerDismiss
        )
    }

    if (state.datePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = Assistant.today()
                .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )

        AssistantDatePickerDialog(
            datePickerState = datePickerState,
            onDismissRequest = viewModel::onPickerDialogDismiss,
            onConfirm = { millis ->
                millis?.let {
                    val date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                    viewModel.onDatePicked(
                        isoDate = date.toString(),
                        label = date.format(DateTimeFormatter.ofPattern(GERMAN_DATE))
                    )
                } ?: viewModel.onPickerDialogDismiss()
            }
        )
    }

    if (state.timePicker) {
        val now = LocalTime.now(Assistant.clock())
        val timePickerState = rememberTimePickerState(
            initialHour = now.hour,
            initialMinute = 0,
            is24Hour = true
        )

        AssistantTimePickerDialog(
            timePickerState = timePickerState,
            onDismissRequest = viewModel::onPickerDialogDismiss,
            onConfirm = { hour, minute ->
                viewModel.onTimePicked(
                    LocalTime.of(hour, minute).format(DateTimeFormatter.ofPattern(TIME_PATTERN))
                )
            }
        )
    }
}

/**
 * The screen without the ViewModel - conversation, input and the way back to the end.
 *
 * Separate from [AssistantScreen] so the preview has something to render: `viewModel()` needs
 * a `ViewModelStoreOwner`, and the preview renderer provides none. Every screen in this app is cut
 * this way, and it is the reason the assistant preview stayed empty until now.
 */
@Composable
private fun AssistantContent(
    state: AssistantUiState,
    examples: List<AssistantSuggestion>,
    functions: List<AssistantFunctionGroup>,
    onBack: () -> Unit,
    onOpenHelpCatalog: (() -> Unit)?,
    onRestartClick: () -> Unit,
    onHistoryClick: () -> Unit,
    onCapabilitiesClick: () -> Unit,
    onHelpClick: () -> Unit,
    onLearntClick: () -> Unit,
    onRecentClick: (Long) -> Unit,
    onUsualClick: (AssistantConversation) -> Unit,
    onSelectFilter: (String?) -> Unit,
    onListenCancel: () -> Unit,
    onListenAccept: () -> Unit,
    onListenSend: () -> Unit,
    onListenRetry: () -> Unit,
    onSuggestionClick: (AssistantSuggestion) -> Unit,
    onChipClick: (AssistantChip) -> Unit,
    onSummaryRowClick: (String) -> Unit,
    onInputChange: (String) -> Unit,
    onCompletionClick: (AssistantChip) -> Unit,
    onMessageEdit: (String) -> Unit,
    onMessageSendAgain: (String) -> Unit,
    onNotMeant: (AssistantMessage) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onSpeak: () -> Unit
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // The list stays at the end: a new message appearing below the edge would look as if nothing
    // had happened. A preview arrives after its offer and makes the last answer taller - that is
    // new below the edge as well, so it moves the list too.
    val lastHasPreview = state.messages.lastOrNull { it.role == AssistantRole.BOT }?.preview != null
    LaunchedEffect(state.messages.size, state.isThinking, lastHasPreview) {
        if (state.messages.isNotEmpty()) listState.animateScrollToEnd()
    }

    // Back to the welcome pane starts at its top. The list keeps its offset across the swap, so the
    // greeting opened scrolled to the bottom of the function list.
    LaunchedEffect(state.showWelcome) {
        if (state.showWelcome) listState.scrollToItem(0)
    }

    // `derivedStateOf`, because the value could change on *every* scroll frame while the button
    // only knows two states - without it the whole bar would recompose while scrolling.
    val isAtBottom by remember { derivedStateOf { !listState.canScrollForward } }

    // "Gern, ich lege eine Notiz an" right over a card that is called "Notiz anlegen" says it twice.
    val messages = state.messages.filterNot { message ->
        message.announces?.let { heading -> AssistantOnce.announces(message.text.asString(), heading.asString()) } == true
    }
    // Where the name of the running operation was written last, and whether that is still to be seen.
    val naming = messages.indexOfLast { it.id == state.topicSince || it.summaryTitle != null }
    val isNamed by remember(naming) { derivedStateOf { listState.firstVisibleItemIndex <= naming } }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            // While something is running its name stands here and "Assistent" moves underneath:
            // half way through a seven-step operation, "where am I?" is answered by the operation
            // and not by the app. With nothing running the header is the plain title - the welcome
            // pane greets in full sentences right underneath, and a subtitle repeating that promise
            // in small print only pushed everything down.
            // At the top stands where one is - at the bottom what it is about right now. It used to
            // be the other way round, and then the typed question stood there as the heading: two
            // lines, half under the buttons, and with every question the bar jumped to a different
            // height.
            // Only while something is being asked, and once nothing on the screen says it: right over
            // "Gern, ich lege eine Notiz an" or a card with that name the bar said it once more.
            AssistantTopBar(
                title = stringResource(R.string.assistant_title),
                subtitle = state.topic?.asString().takeIf { state.isAnswering && !isNamed },
                onNavigationClick = onBack,
                actions = {
                    // Starting over is the one action reached often enough to sit in the bar. The
                    // history moved into the menu beside it: it is read far less often than a new
                    // conversation is begun, and the welcome pane offers the last two anyway.
                    AssistantTooltipAction(
                        imageVector = Icons.Outlined.MapsUgc,
                        contentDescription = stringResource(R.string.assistant_action_new_chat),
                        onClick = onRestartClick,
                        enabled = state.messages.isNotEmpty()
                    )

                    // Everything else goes in the menu, in two named blocks. Before, five
                    // unrelated entries stood under each other and the reader had to work out for
                    // each one whether it changed the conversation or left it alone - which is
                    // exactly what a heading answers before it is asked.
                    AssistantMoreActions { dismiss ->
                        AssistantMenuSection(
                            text = stringResource(R.string.assistant_menu_section_chat)
                        )
                        AssistantMoreActionsItem(
                            text = stringResource(R.string.assistant_action_history),
                            imageVector = Icons.Outlined.History,
                            dismiss = dismiss,
                            onClick = onHistoryClick,
                            enabled = state.history.isNotEmpty(),
                            // The count answers "is there anything in there?" before the sheet has
                            // to be opened to find out.
                            trailing = state.historyCount
                                .takeIf { it > 0 }
                                ?.toString()
                        )

                        AssistantMoreActionsItem(
                            text = stringResource(R.string.assistant_learnt_title),
                            supporting = stringResource(R.string.assistant_learnt_menu_hint),
                            imageVector = Icons.Outlined.School,
                            dismiss = dismiss,
                            onClick = onLearntClick,
                            trailing = state.learnt.size
                                .takeIf { it > 0 }
                                ?.toString()
                        )

                        AssistantMenuSection(
                            text = stringResource(R.string.assistant_menu_section_help)
                        )
                        AssistantMoreActionsItem(
                            text = stringResource(R.string.assistant_capabilities_title),
                            supporting = stringResource(R.string.assistant_capabilities_menu_hint),
                            imageVector = Icons.Outlined.AutoAwesome,
                            dismiss = dismiss,
                            onClick = onCapabilitiesClick
                        )
                        AssistantMoreActionsItem(
                            // Not "Hilfe": that is what the block is called.
                            text = stringResource(R.string.assistant_help_subtitle),
                            imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                            dismiss = dismiss,
                            onClick = onHelpClick
                        )
                        if (onOpenHelpCatalog != null) {
                            AssistantMoreActionsItem(
                                text = stringResource(R.string.assistant_action_all_topics),
                                imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                                dismiss = dismiss,
                                onClick = onOpenHelpCatalog
                            )
                        }
                    }
                }
            )
        }
    ) { paddingValues ->
        // The input lies *above* the conversation, not below it: that way content disappears under
        // it instead of being cut off at a hard edge. Its height is measured and used as the
        // list's bottom inset - otherwise the last message would sit behind it.
        var inputHeight by remember { mutableStateOf(0.dp) }
        val density = LocalDensity.current

        // **The end holds when the window changes size.** A lazy list keeps its first visible item
        // when the keyboard opens or closes, not its last one - and the room under the list grows
        // a frame later, once the input row has measured the navigation bar it carries without a
        // keyboard. So a conversation that stood at its end with the keyboard open stopped that bar
        // short of it once the keyboard went away, and the button to the end stayed on screen.
        // Only a scroll leaves the end: whoever was there and lost it
        // without scrolling is taken back, whoever had scrolled up keeps their place.
        val followsEnd by rememberUpdatedState(!state.showWelcome && state.messages.isNotEmpty())
        LaunchedEffect(listState) {
            var isAtEnd = true
            snapshotFlow { listState.canScrollForward to listState.isScrollInProgress }
                .collect { (canScrollForward, isScrolling) ->
                    when {
                        !canScrollForward -> isAtEnd = true
                        isScrolling -> isAtEnd = false
                        isAtEnd && followsEnd -> listState.scrollToEnd()
                    }
                }
        }

        // Sideways the free edges are the sides: the navigation bar sits on one, the cutout on the
        // other. They are added to the usual margin instead of replacing it, so the conversation
        // keeps its 16 dp from the content edge in both orientations.
        val layoutDirection = LocalLayoutDirection.current
        val sideInsets = WindowInsets.systemBars
            .union(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Horizontal)
            .asPaddingValues()
        val startInset = sideInsets.calculateStartPadding(layoutDirection)
        val endInset = sideInsets.calculateEndPadding(layoutDirection)

        val twoColumn = isAssistantTwoColumn()
        val contentMaxWidth = assistantContentMaxWidth(twoColumn)
        // **A field is never wider than a column** - the app's rule for fields, cards and buttons on a
        // wide window. Across a tablet lying down the input ran 1144 dp from the first letter to the
        // arrow; it belongs to the conversation, a page of one column, and stands in the middle at
        // one column even where the welcome pane above it takes two.
        val fieldMaxWidth = assistantContentMaxWidth(twoColumn = false)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
                .imePadding()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // **As wide as a page of the app, and in the middle**: one column ([AssistantStyle.columnWidth]),
                    // or two and their gap where the app takes two (see [assistantContentMaxWidth]).
                    // Only the conversation: the bar below it stays white from edge to edge, as the
                    // app's navigation bar does.
                    .wrapContentWidth(Alignment.CenterHorizontally)
                    .widthIn(max = contentMaxWidth)
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(
                        start = AssistantContentInset + startInset,
                        end = AssistantContentInset + endInset,
                        top = 12.dp,
                        bottom = inputHeight + 12.dp
                    ),
                    // A short conversation sits at the bottom next to the input, not at the top under
                    // the bar: messages grow upwards, and a single sentence with a screenful of
                    // emptiness below it looks as if something were missing. The welcome pane, by
                    // contrast, stands at the top - it is a page, not a conversation.
                    verticalArrangement = Arrangement.spacedBy(
                        space = 10.dp,
                        alignment = if (state.showWelcome) Alignment.Top else Alignment.Bottom
                    )
                ) {
                    if (state.showWelcome) {
                        item(key = "welcome") {
                            AssistantWelcome(
                                suggestions = state.starters,
                                recent = state.history,
                                examples = examples,
                                functions = functions,
                                selectedFilter = state.functionFilter,
                                onSuggestionClick = onSuggestionClick,
                                onRecentClick = onRecentClick,
                                onShowHistory = onHistoryClick,
                                onSelectFilter = onSelectFilter,
                                userName = state.userName,
                                twoColumn = twoColumn,
                                usual = state.usual,
                                onUsualClick = onUsualClick
                            )
                        }
                    }

                    items(
                        count = messages.size,
                        key = { messages[it].id }
                    ) { position ->
                        val message = messages[position]
                        val question = messages.subList(0, position).lastOrNull { it.role == AssistantRole.USER }

                        AssistantMessageItem(
                            message = message,
                            // A line across the conversation starts a new group: the answer under it
                            // carries its icon again.
                            isGrouped = position > 0 && message.divider == null &&
                                    messages[position - 1].role == message.role,
                            isContinued = messages.getOrNull(position + 1)
                                ?.takeIf { it.divider == null }?.role == message.role,
                            onChipClick = onChipClick,
                            onSummaryRowClick = onSummaryRowClick,
                            onEdit = onMessageEdit,
                            onSendAgain = onMessageSendAgain,
                            canSend = state.isInputEnabled,
                            // Only what was said last can still be put right; the talk has moved on from
                            // everything before it.
                            onNotMeant = onNotMeant.takeIf { position == messages.lastIndex },
                            question = question?.text?.asString().orEmpty(),
                            // A new message slides into place instead of appearing. One that goes is
                            // gone at once: the scroll to the top of the greeting (see above) drops a
                            // fade that has begun without having the list drawn again, and the old
                            // conversation stood behind the greeting for good.
                            modifier = Modifier.animateItem(fadeOutSpec = null)
                        )
                    }

                    if (state.isThinking) {
                        item(key = "thinking") {
                            // On the same line as the answers: icon plus gap. Otherwise the indicator
                            // would start further left than any bubble above it.
                            AssistantThinkingIndicator(
                                text = state.thinkingText?.asString(),
                                modifier = Modifier.padding(start = THINKING_INDENT)
                            )
                        }
                    }

                    // **The end, as an item.** Scrolling to the bottom of a lazy list is not the same
                    // as scrolling to its last message: a list can only scroll an item to the *top* of
                    // the view, so aiming at the last message leaves whatever is below it - its chips,
                    // the bottom padding, the room the input row needs - still out of sight. With a
                    // sliver of nothing as the final item, aiming at that one lands exactly at the end,
                    // and it stays exact however tall the last message happens to be.
                    item(key = END_ANCHOR) {
                        Spacer(modifier = Modifier.height(1.dp))
                    }
                }

                // The way back to the end: it appears only when it is needed.
                //
                // Shown and hidden through opacity rather than `AnimatedVisibility`: inside this `Box`
                // that call would reach for the `ColumnScope` above, while `Modifier.align` belongs to
                // the `BoxScope` - two scopes the compiler rightly refuses to mix.
                val showJump = !isAtBottom && state.messages.isNotEmpty()

                // **It grows in and shrinks away, it does not fade.** Fading it meant
                // `Modifier.alpha`, and that one clips to its bounds for as long as the value is under
                // 1 - which is exactly the one thing a shadow must not be, since a shadow is drawn
                // *outside* the shape that casts it. So through the whole 180 ms of the blend the
                // shadow was cut off square at the edge of the circle, and at rest - alpha back at 1,
                // clipping gone - it looked right again. A bug one only ever caught a glimpse of.
                //
                // A scale is a transform and clips nothing, and it is what Material has a floating
                // button appear with anyway.
                val jumpScale by animateFloatAsState(
                    targetValue = if (showJump) 1f else 0f,
                    animationSpec = tween(durationMillis = JUMP_MOTION_MILLIS),
                    label = JUMP_LABEL
                )

                if (jumpScale > 0f) {
                    // **A button that floats is a floating action button.** It used to be an icon
                    // button dressed up as one: a fixed 44 dp box with a shadow and an outline drawn
                    // around it by hand. An icon button brings its own container size along, and that
                    // size is no longer square in this Material version, so the hand-drawn circle was
                    // stretched over an oblong one and came out as an egg with a ring beside it.
                    //
                    // The real component sizes itself, keeps the shadow Material specifies for
                    // something lifted over the page, and needs neither outline nor shadow of ours. It
                    // is filled in the brand - the same green the host app fills its own floating
                    // button with - which is also what makes it visible in both themes, the thing the
                    // grey ground never managed.
                    // The box carries the place on the page: the button's own modifier ends up inside
                    // its tooltip, where `align` means nothing, and the button stood in the top left
                    // corner over the first message. 4 dp less than the
                    // input row's margin: the button keeps that much empty touch target around its
                    // disc, and the disc is what has to stand flush with the microphone below.
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 12.dp + endInset, bottom = inputHeight + 4.dp)
                    ) {
                        AssistantTooltip(text = stringResource(R.string.assistant_action_to_end)) {
                            SmallFloatingActionButton(
                                onClick = {
                                    // Not animated: whoever presses the button wants to be at the
                                    // bottom now, not to travel past a thousand rows.
                                    scope.launch { listState.scrollToEnd() }
                                },
                                modifier = Modifier
                                    .graphicsLayer {
                                        scaleX = jumpScale
                                        scaleY = jumpScale
                                    },
                                // Round like the host app's own floating button, not the rounded square
                                // Material would default to.
                                shape = CircleShape,
                                containerColor = assistantBrandColor,
                                contentColor = assistantOnBrandColor,
                                elevation = FloatingActionButtonDefaults.elevation()
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ArrowDownward,
                                    contentDescription = stringResource(R.string.assistant_action_to_end)
                                )
                            }
                        }
                    }
                }
            }

            // While the assistant is listening, the whole row gives way: speaking is a different
            // mode, and a keyboard standing under a waveform invites two things at once.
            val bottomRow: @Composable (Modifier) -> Unit = { rowModifier ->
                if (state.isListening) {
                    AssistantVoiceOverlay(
                        typed = state.input,
                        transcript = state.transcript,
                        status = state.voice,
                        level = state.voiceLevel,
                        isClosing = state.isDictationClosing,
                        onCancel = onListenCancel,
                        onAccept = onListenAccept,
                        onSend = onListenSend,
                        onRetry = onListenRetry,
                        contentMaxWidth = fieldMaxWidth,
                        modifier = rowModifier
                    )
                } else {
                    AssistantInputBar(
                        isAnswering = state.isAnswering,
                        value = state.input,
                        enabled = state.isInputEnabled,
                        isThinking = state.isThinking,
                        canSpeak = state.canSpeak,
                        onValueChange = onInputChange,
                        onSend = onSend,
                        onSpeak = onSpeak,
                        contentMaxWidth = fieldMaxWidth,
                        completions = state.completions,
                        onCompletionClick = onCompletionClick,
                        focusRequest = state.inputFocus,
                        canStop = state.canStop,
                        onStop = onStop,
                        modifier = rowModifier
                    )
                }
            }

            bottomRow(
                Modifier
                    .align(Alignment.BottomCenter)
                    // Measured *before* all inner insets: `onSizeChanged` reports the size of
                    // whatever stands to its right in the chain - here the full row including the
                    // navigation bar inset. That is exactly the room the list needs at the bottom.
                    .onSizeChanged { size ->
                        inputHeight = with(density) { size.height.toDp() }
                    }
            )
        }
    }
}

/**
 * To the very end of the list, at once.
 *
 * It aims at the **last item there is**, not at the last message. Those were the same thing until
 * one counted what is actually in the list: the messages, sometimes the thinking indicator, and now
 * the closing anchor. Aiming at `messages.size` therefore aimed past the end about half the time
 * and short of it the rest, which is why the button never quite arrived.
 */
private suspend fun LazyListState.scrollToEnd() {
    val last = layoutInfo.totalItemsCount - 1
    if (last >= 0) scrollToItem(last)
}

/** The same, drawn on the way - for a message that has just arrived. */
private suspend fun LazyListState.animateScrollToEnd() {
    val last = layoutInfo.totalItemsCount - 1
    if (last >= 0) animateScrollToItem(last)
}

/** Icon (30 dp) plus gap (8 dp) - that is how far the answer bubbles are indented. */
private val THINKING_INDENT = 38.dp

/** The closing sliver every conversation ends with - see the item that carries this key. */
private const val END_ANCHOR = "end"

/** How long the button takes to grow in and to shrink away again. */
private const val JUMP_MOTION_MILLIS = 180
private const val JUMP_LABEL = "assistant-jump-to-end"
private const val GERMAN_DATE = "dd.MM.yyyy"
private const val TIME_PATTERN = "HH:mm"

@AssistantScreenPreviews
@Composable
private fun AssistantScreenPreview() {
    AssistantTheme {
        AssistantContent(
            examples = emptyList(),
            functions = emptyList(),
            state = AssistantUiState(
                messages = listOf(
                    AssistantMessage(
                        id = 1,
                        role = AssistantRole.USER,
                        text = UiText.DynamicString("Wie viele Aufgaben sind noch offen?")
                    ),
                    AssistantMessage(
                        id = 2,
                        role = AssistantRole.BOT,
                        text = UiText.DynamicString("Ich sehe in deinen Aufgaben nach."),
                        icon = AssistantPreviewIcons.SUN
                    )
                ),
                isThinking = true,
                thinkingText = UiText.DynamicString("Ich rufe deine Aufgaben ab …"),
                canSpeak = true
            ),
            onBack = {},
            onOpenHelpCatalog = {},
            onRestartClick = {},
            onHistoryClick = {},
            onCapabilitiesClick = {},
            onHelpClick = {},
            onLearntClick = {},
            onRecentClick = {},
            onUsualClick = {},
            onSelectFilter = {},
            onListenCancel = {},
            onListenAccept = {},
            onListenSend = {},
            onListenRetry = {},
            onSuggestionClick = {},
            onChipClick = {},
            onSummaryRowClick = {},
            onInputChange = {},
            onCompletionClick = {},
            onMessageEdit = {},
            onMessageSendAgain = {},
            onNotMeant = {},
            onSend = {},
            onStop = {},
            onSpeak = {}
        )
    }
}

/** What the ViewModel needs of the device and has no Context to get itself. */
private class AssistantEquipment(
    val index: AssistantIndex,
    val canSpeak: Boolean,
    val history: AssistantHistoryStore,
    val usage: AssistantUsageStore,
    val lessons: AssistantLessonStore
) {

    companion object {

        fun of(context: Context, resources: Resources): AssistantEquipment {
            val build = buildStampOf(context)
            AssistantLearned.keepIn(File(context.applicationContext.cacheDir, LEARNED), build)
            return AssistantEquipment(
                index = Assistant.host().buildIndex(resources),
                canSpeak = AssistantDevice.hasSpeechInput(context),
                history = AssistantHistoryStore(context),
                // What each turn costs, for whoever maintains the app. Counts only, never text.
                usage = AssistantUsageStore(context),
                lessons = AssistantLessonStore(context)
            )
        }

        /** The folder in the app's cache for what the networks learnt - see [AssistantLearned]. */
        private const val LEARNED = "assistantkit"
    }
}

/**
 * When the app was last installed or updated: what the networks learnt belongs to one build (see
 * [AssistantLearned]).
 *
 * Not the version code, which is raised when a release is cut, while the catalogue may change with
 * every build. A package the system cannot find is not a case that happens in a running app; the
 * zero is there so that the failure is not a screen that does not open.
 */
private fun buildStampOf(context: Context): Long = runCatching {
    context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
}.getOrDefault(0L)