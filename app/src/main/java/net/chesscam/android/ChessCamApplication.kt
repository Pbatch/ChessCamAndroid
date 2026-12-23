package net.chesscam.android

import android.app.Application
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import net.chesscam.android.lichess.LichessAuth
import net.chesscam.android.lichess.LichessClient
import net.chesscam.android.vision.PieceModel

sealed interface ModelState {
    data object Loading : ModelState
    data class Ready(val model: PieceModel) : ModelState
    data class Failed(val reason: String) : ModelState
}

class ChessCamApplication : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _model = MutableStateFlow<ModelState?>(null)
    val model = _model.asStateFlow()
    val lichess = LichessClient()
    val auth by lazy { LichessAuth(this, lichess, scope) }

    /** Loads the model, unless it is loaded or loading */
    fun loadModel() {
        if (_model.value is ModelState.Loading || _model.value is ModelState.Ready) return
        _model.value = ModelState.Loading
        scope.launch(Dispatchers.Default) {
            _model.value = try {
                ModelState.Ready(PieceModel.load(this@ChessCamApplication))
            } catch (e: Exception) {
                Log.e("ChessCam", "Unable to load the model", e)
                ModelState.Failed(e.message ?: e.toString())
            }
        }
    }
}
