package net.chesscam.android

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import net.chesscam.android.lichess.LichessAuth
import net.chesscam.android.lichess.User
import net.chesscam.android.mode.Mode
import net.chesscam.android.mode.ModeViewModel
import net.chesscam.android.ui.HomeScreen
import net.chesscam.android.ui.ModeScreen
import net.chesscam.android.vision.PieceModel

class MainActivity : ComponentActivity() {
    private val app get() = application as ChessCamApplication

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        app.loadModel()
        if (savedInstanceState == null) finishSignIn(intent)
        setContent {
            MaterialTheme(darkColorScheme(primary = Color(0xFF00C8D6))) {
                Surface(Modifier.fillMaxSize()) { App(app, onSignIn = { app.auth.signIn(this) }) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        finishSignIn(intent)
    }

    private fun finishSignIn(intent: Intent) {
        val uri = intent.data ?: return
        if (uri.toString().startsWith(LichessAuth.REDIRECT_URI)) app.auth.onRedirect(uri)
    }
}

// The model is loaded before a view model that needs it can be made, so it can't be a parameter's default
@SuppressLint("ComposeViewModelInjection")
@Composable
private fun App(app: ChessCamApplication, onSignIn: () -> Unit) {
    val navigation = rememberNavController()
    val user by app.auth.user.collectAsStateWithLifecycle()
    val error by app.auth.error.collectAsStateWithLifecycle()
    NavHost(navigation, startDestination = HOME, modifier = Modifier.safeDrawingPadding()) {
        composable(HOME) {
            HomeScreen(user, error, {
                navigation.navigate(it.name) { launchSingleTop = true }
            }, onSignIn, app.auth::signOut)
        }
        for (mode in Mode.entries) {
            composable(mode.name) {
                RequireLichess(mode, user, error, onSignIn) {
                    RequireCamera(mode) {
                        RequireModel(app) { model ->
                            val vm = viewModel { ModeViewModel(app, mode, model, user) }
                            ModeScreen(vm, user, onSignIn)
                        }
                    }
                }
            }
        }
    }
}

private const val HOME = "home"

@Composable
private fun Message(content: @Composable () -> Unit) = Column(
    Modifier.fillMaxSize().padding(24.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
) { content() }

@Composable
private fun RequireLichess(
    mode: Mode,
    user: User?,
    error: String?,
    onSignIn: () -> Unit,
    content: @Composable () -> Unit
) {
    if (mode.lichessReason == null || user != null) return content()
    Message {
        Text(stringResource(mode.lichessReason), textAlign = TextAlign.Center)
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
        Button(onSignIn) { Text(stringResource(R.string.common_signInLichess)) }
    }
}

@Composable
private fun RequireCamera(mode: Mode, content: @Composable () -> Unit) {
    val context = LocalContext.current
    fun allowed() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(allowed()) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    // It may have been allowed in the settings meanwhile
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = allowed() }
    if (granted || mode == Mode.UPLOAD) return content()
    LaunchedEffect(Unit) { request.launch(Manifest.permission.CAMERA) }
    Message {
        Text(stringResource(R.string.app_cameraPermission), textAlign = TextAlign.Center)
        Button({ request.launch(Manifest.permission.CAMERA) }) { Text(stringResource(R.string.app_allowCamera)) }
        // Once refused twice, Android no longer asks
        TextButton({
            val app = Uri.fromParts("package", context.packageName, null)
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app))
        }) { Text(stringResource(R.string.app_openSettings)) }
    }
}

@Composable
private fun RequireModel(app: ChessCamApplication, content: @Composable (PieceModel) -> Unit) {
    val state by app.model.collectAsStateWithLifecycle()
    when (val model = state) {
        is ModelState.Ready -> content(model.model)

        is ModelState.Failed -> Message {
            Text(stringResource(R.string.app_modelFailed, model.reason), textAlign = TextAlign.Center)
            Button(app::loadModel) { Text(stringResource(R.string.app_retry)) }
        }

        ModelState.Loading, null -> Message {
            CircularProgressIndicator()
            Text(stringResource(R.string.common_loadingModel))
        }
    }
}
