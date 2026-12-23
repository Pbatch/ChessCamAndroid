package net.chesscam.android.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.CancellationException
import net.chesscam.android.R
import net.chesscam.android.lichess.describeLichessError

/** A button that opens a menu. [items] gets a function that closes it. */
@Composable
fun MenuButton(
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    items: @Composable (close: () -> Unit) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(open, onDismissRequest = { open = false }) { items { open = false } }
    }
}

@Composable
fun MenuItem(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    DropdownMenuItem(text = { Text(text) }, onClick = onClick, modifier = modifier, enabled = enabled)

/** Items loaded from Lichess each time the menu opens */
@Composable
fun <T> LoadedItems(load: suspend () -> List<T>, empty: String, name: (T) -> String, onClick: (T) -> Unit) {
    val context = LocalContext.current
    var loaded by remember { mutableStateOf<Result<List<T>>?>(null) }
    LaunchedEffect(Unit) {
        loaded = try {
            Result.success(load())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    val result = loaded
    if (result == null) {
        MenuItem("…", enabled = false) { }
        return
    }
    result.onSuccess { items ->
        if (items.isEmpty()) MenuItem(empty, enabled = false) { }
        for (item in items) MenuItem(name(item)) { onClick(item) }
    }.onFailure {
        MenuItem(context.describeLichessError(it), enabled = false) { }
    }
}

@Composable
fun SignInItem(close: () -> Unit, signIn: () -> Unit) = MenuItem(stringResource(R.string.common_signInLichess)) {
    close()
    signIn()
}
