package net.chesscam.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import net.chesscam.android.R
import net.chesscam.android.lichess.User
import net.chesscam.android.mode.Mode

@Composable
fun HomeScreen(
    user: User?,
    error: String?,
    onMode: (Mode) -> Unit,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displaySmall)
        for (mode in Mode.entries) {
            Card(onClick = { onMode(mode) }, modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(mode.title), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(mode.description), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
        if (user == null) {
            TextButton(onSignIn) { Text(stringResource(R.string.common_signInLichess)) }
        } else {
            Text(stringResource(R.string.app_signedInAs, user.username))
            TextButton(onSignOut) { Text(stringResource(R.string.account_signOut)) }
        }
        FaqButton()
    }
}
