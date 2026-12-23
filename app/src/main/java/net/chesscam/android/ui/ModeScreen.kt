package net.chesscam.android.ui

import android.content.ClipData
import android.content.Intent
import android.content.pm.ActivityInfo
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.chesscam.android.R
import net.chesscam.android.lichess.User
import net.chesscam.android.mode.BroadcastController
import net.chesscam.android.mode.Mode
import net.chesscam.android.mode.ModeViewModel
import net.chesscam.android.mode.PlayClock
import net.chesscam.android.mode.PlayController
import net.chesscam.android.mode.TimeControl
import net.chesscam.core.Color as Side

@Composable
fun ModeScreen(vm: ModeViewModel, user: User?, onSignIn: () -> Unit, modifier: Modifier = Modifier) {
    var front by rememberSaveable { mutableStateOf(false) }
    val activity = LocalActivity.current
    if (vm.mode != Mode.UPLOAD && activity != null) {
        // The camera's view is wide, as is a board seen from its side
        DisposableEffect(activity) {
            val before = activity.requestedOrientation
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            onDispose { activity.requestedOrientation = before }
        }
    }
    // A game can outlast the screen's timeout, which would stop the camera
    val view = LocalView.current
    DisposableEffect(view, vm.playing) {
        view.keepScreenOn = vm.playing
        onDispose { view.keepScreenOn = false }
    }
    // A video has no picture to read while the app is hidden
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (vm.mode == Mode.UPLOAD) vm.pause() }

    // Large screens ignore the orientation asked for, so both shapes have to work
    BoxWithConstraints(modifier.fillMaxSize()) {
        val (width, height) = maxWidth to maxHeight
        if (width > height) {
            Row {
                Sidebar(vm, user, onSignIn, onSwitchCamera = { front = !front }, Modifier.width(width * 0.36f))
                Feed(vm, front, Modifier.weight(1f).fillMaxSize())
            }
        } else {
            Column {
                Feed(vm, front, Modifier.fillMaxWidth().height(height * 0.4f))
                Sidebar(vm, user, onSignIn, onSwitchCamera = { front = !front }, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Feed(vm: ModeViewModel, front: Boolean, modifier: Modifier = Modifier) {
    val crop by vm.recorder.crop.collectAsStateWithLifecycle()
    val fps by vm.recorder.fps.collectAsStateWithLifecycle()
    val video = vm.video
    val outline = MaterialTheme.colorScheme.primary
    Column(modifier.background(Color.Black)) {
        Row(Modifier.weight(1f).fillMaxWidth()) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                if (video != null) {
                    VideoFeed(video, Modifier.fillMaxSize())
                } else {
                    CameraFeed(vm.recorder, front, { vm.say(R.string.camera_startFailed) }, Modifier.fillMaxSize())
                }
                Canvas(Modifier.fillMaxSize()) {
                    crop?.let {
                        val shown = cropInView(it, size, mirrored = front && video == null)
                        drawRect(outline, shown.topLeft, shown.size, style = Stroke(2.dp.toPx()))
                    }
                }
                if (vm.playing && crop == null) {
                    Text(
                        stringResource(R.string.app_findingBoard),
                        Modifier.align(Alignment.TopCenter).padding(8.dp).background(Color(0xA0000000)).padding(8.dp),
                        color = Color.White
                    )
                }
                fps?.let {
                    Text(
                        stringResource(R.string.camera_fps, "%.1f".format(it)),
                        Modifier.align(Alignment.TopEnd).padding(8.dp),
                        color = Color.White
                    )
                }
            }
            if (vm.engineOn) EvalBar(vm.analysis, Modifier.fillMaxHeight())
        }
        Controls(vm)
    }
}

@Composable
private fun Controls(vm: ModeViewModel) {
    val video = vm.video
    val start = when (vm.mode) {
        Mode.RECORD, Mode.BROADCAST -> R.string.camera_record
        Mode.PLAY -> R.string.camera_startDetecting
        Mode.UPLOAD -> R.string.video_play
    }
    val label = if (vm.playing) R.string.camera_pause else vm.blocked ?: start
    if (video != null && vm.videoLoaded) {
        Slider(
            value = video.position.toFloat(),
            onValueChange = { video.seek(it.toLong()) },
            valueRange = 0f..maxOf(1f, video.duration.toFloat()),
            modifier = Modifier.padding(horizontal = 16.dp)
        )
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(vm::togglePlaying, enabled = vm.blocked == null) { Text(stringResource(label)) }
        // Play mode's game comes from Lichess, so it has nothing to reset or time
        if (vm.mode != Mode.PLAY) ResetButton(vm::reset)
        if (video != null) {
            TextButton(video::nextSpeed) { Text(stringResource(R.string.video_speedValue, "${video.speed.toInt()}")) }
            Text("${formatTime(video.position)} / ${formatTime(video.duration)}", color = Color.White)
        } else if (vm.mode != Mode.PLAY) {
            val rec = if (vm.playing) "${stringResource(R.string.camera_rec)} " else ""
            Text(rec + formatTime(vm.elapsed), color = if (vm.playing) Color.Red else Color.White)
        }
    }
}

/** Asks for a second press, as a reset can't be undone */
@Composable
private fun ResetButton(onReset: () -> Unit) {
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(armed) {
        if (armed) {
            delay(3000)
            armed = false
        }
    }
    TextButton({
        if (armed) onReset()
        armed = !armed
    }) {
        Text(stringResource(if (armed) R.string.reset_confirm else R.string.camera_reset), maxLines = 1)
    }
}

@Composable
private fun Sidebar(
    vm: ModeViewModel,
    user: User?,
    onSignIn: () -> Unit,
    onSwitchCamera: () -> Unit,
    modifier: Modifier = Modifier
) {
    val game by vm.recorder.game.collectAsStateWithLifecycle()
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        for ((source, message) in vm.errors.messages) {
            Text(message, color = MaterialTheme.colorScheme.error)
            TextButton({ vm.errors.clear(source) }) { Text(stringResource(R.string.common_dismissError)) }
        }
        // The hint stands in for a start button that can't be pressed
        val status = vm.status.ifEmpty { listOfNotNull(vm.blocked?.let { stringResource(it) }) }
        for (line in status) Text(line, style = MaterialTheme.typography.bodyMedium)

        val side = vm.play?.selected?.color ?: Side.WHITE
        val clock = vm.play?.clock
        val opponent = if (side == Side.WHITE) Side.BLACK else Side.WHITE
        if (clock != null) Clock(clock, opponent)
        Board(game.fen, game.lastMove, flipped = side == Side.BLACK, Modifier.fillMaxWidth())
        if (clock != null) Clock(clock, side)
        Text(game.moves, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)

        HorizontalDivider()
        if (vm.mode != Mode.UPLOAD) {
            OutlinedButton(onSwitchCamera, Modifier.fillMaxWidth(), enabled = !vm.playing) {
                Text(stringResource(R.string.app_switchCamera))
            }
        }
        if (vm.mode == Mode.UPLOAD) VideoButton(vm)
        if (vm.mode == Mode.RECORD || vm.mode == Mode.UPLOAD) {
            PositionButton(vm)
            ExportButtons(vm, user, onSignIn)
        }
        if (vm.mode != Mode.PLAY) EngineSwitch(vm.engineOn, vm::switchEngine)
        vm.play?.let { GameButton(it, enabled = !vm.playing) }
        vm.broadcast?.let { BroadcastButtons(it, enabled = !vm.playing) }
        FaqButton(Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun EngineSwitch(on: Boolean, onSwitch: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onSwitch),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(R.string.account_engine), Modifier.weight(1f))
        Switch(on, onCheckedChange = null)
    }
}

@Composable
private fun Clock(clock: PlayClock, side: Side) {
    var now by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(clock) {
        while (true) {
            now = android.os.SystemClock.elapsedRealtime()
            delay(200)
        }
    }
    Text(formatTime(clock.remaining(side, now)), style = MaterialTheme.typography.titleLarge)
}

@Composable
private fun VideoButton(vm: ModeViewModel) {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.loadVideo(uri)
    }
    OutlinedButton({ pick.launch(arrayOf("video/*")) }, Modifier.fillMaxWidth(), enabled = !vm.playing) {
        Text(stringResource(R.string.video_choose))
    }
}

@Composable
private fun PositionButton(vm: ModeViewModel) {
    val standard = stringResource(R.string.position_standard)
    MenuButton(stringResource(R.string.position_label, "…"), enabled = !vm.playing) { close ->
        MenuItem(standard) {
            close()
            vm.setStandardPosition()
        }
        for ((label, turn) in listOf(
            R.string.position_detectWhite to Side.WHITE,
            R.string.position_detectBlack to Side.BLACK
        )) {
            MenuItem(stringResource(label), enabled = vm.video == null || vm.videoLoaded) {
                close()
                vm.detectPosition(turn)
            }
        }
    }
}

@Composable
private fun ExportButtons(vm: ModeViewModel, user: User?, onSignIn: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val share = stringResource(R.string.app_sharePgn)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton({
            val pgn = vm.pgn
            scope.launch {
                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("PGN", pgn)))
                vm.say(R.string.common_copiedPgn)
            }
        }, Modifier.weight(1f)) { Text(stringResource(R.string.common_copyPgn)) }
        OutlinedButton({
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, vm.pgn)
            context.startActivity(Intent.createChooser(send, share))
        }, Modifier.weight(1f)) { Text(share) }
    }
    MenuButton(stringResource(R.string.export_button)) { close ->
        MenuItem(stringResource(R.string.export_open)) {
            close()
            vm.openInLichess { CustomTabsIntent.Builder().build().launchUrl(context, it) }
        }
        HorizontalDivider()
        MenuItem(stringResource(R.string.export_addToStudy), enabled = false) { }
        if (user == null) {
            SignInItem(close, onSignIn)
        } else {
            LoadedItems({ vm.studies(user) }, stringResource(R.string.common_noStudies), { it.name }) {
                close()
                vm.addToStudy(user, it)
            }
        }
    }
}

@Composable
private fun GameButton(play: PlayController, enabled: Boolean) {
    val label = play.selected?.let { stringResource(R.string.play_selectedGame, it.opponent) }
        ?: stringResource(R.string.play_selectGame)
    MenuButton(label, enabled = enabled) { close ->
        LoadedItems(play::games, stringResource(R.string.app_noGames), { "${it.opponent} (${it.id})" }) {
            close()
            play.select(it)
        }
    }
}

@Composable
private fun BroadcastButtons(broadcast: BroadcastController, enabled: Boolean) {
    val round = broadcast.round?.let { stringResource(R.string.study_selected, it.name) }
        ?: stringResource(R.string.study_select)
    MenuButton(round, enabled = enabled) { close ->
        LoadedItems(broadcast::rounds, stringResource(R.string.common_noStudies), { it.name }) {
            close()
            broadcast.round = it
        }
    }
    val board = broadcast.board?.let { stringResource(R.string.boardNumber_selected, it.toString()) }
        ?: stringResource(R.string.boardNumber_select)
    MenuButton(board, enabled = enabled) { close ->
        for (number in 1..BroadcastController.BOARDS) {
            MenuItem(stringResource(R.string.boardNumber_item, number.toString())) {
                close()
                broadcast.board = number
            }
        }
    }
    val none = stringResource(R.string.timeControl_none)
    fun name(control: TimeControl) = control.name ?: none
    val chosen = broadcast.timeControl
    val time = if (chosen == TimeControl.UNKNOWN) {
        stringResource(R.string.timeControl_select)
    } else {
        stringResource(R.string.timeControl_selected, name(chosen))
    }
    MenuButton(time, enabled = enabled) { close ->
        for (control in listOf(TimeControl.NO_CLOCK) + TimeControl.PRESETS) {
            MenuItem(name(control)) {
                close()
                broadcast.timeControl = control
            }
        }
    }
}
