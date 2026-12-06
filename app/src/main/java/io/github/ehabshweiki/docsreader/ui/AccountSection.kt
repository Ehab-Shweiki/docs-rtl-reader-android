package io.github.ehabshweiki.docsreader.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ehabshweiki.docsreader.AppViewModel
import io.github.ehabshweiki.docsreader.R
import io.github.ehabshweiki.docsreader.SignInState
import io.github.ehabshweiki.docsreader.core.Account
import java.text.DateFormat
import java.util.Date

/** صفحة إنشاء رمز دقيق الصلاحيات، معبّأة بما يحتاجه التطبيق (docs/github-token.md). */
private const val NEW_TOKEN_URL =
    "https://github.com/settings/personal-access-tokens/new?name=Docs+RTL+Reader" +
        "&description=Read+private+repositories+and+comment+from+the+Android+app" +
        "&contents=read&pull_requests=write&issues=write"

/** قسم حساب GitHub في الإعدادات: لصق الرمز والدخول، أو الحساب المسجَّل والخروج. */
@Composable
fun AccountSection(vm: AppViewModel, account: Account?) {
    Text(stringResource(R.string.github_account), style = MaterialTheme.typography.titleSmall)
    if (!vm.endpoints.isReal) {
        // نسخة debug موجَّهة إلى خادم وهمي: تنبيه كي لا يُلصق رمز حقيقي
        Text("DEBUG: fake GitHub at ${vm.endpoints.apiBase}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
    if (account == null) SignedOut(vm) else SignedIn(vm, account)
}

@Composable
private fun SignedOut(vm: AppViewModel) {
    val state by vm.signIn.collectAsStateWithLifecycle()
    // الرمز لا يُحفظ مع حالة الشاشة: يبقى في الذاكرة حتى الدخول فقط
    var token by remember { mutableStateOf("") }
    var visible by rememberSaveable { mutableStateOf(false) }
    val checking = state == SignInState.Checking
    val submit = { if (token.isNotBlank()) vm.signIn(token) }
    // رسالة الرفض تخص الرمز المكتوب: لا تبقى بعد مغادرة الشاشة
    DisposableEffect(Unit) { onDispose { vm.clearSignInError() } }

    Text(stringResource(R.string.sign_in_intro), style = MaterialTheme.typography.bodyMedium)
    OutlinedTextField(
        value = token,
        onValueChange = {
            token = it
            vm.clearSignInError()
        },
        modifier = Modifier.fillMaxWidth().testTag("token"),
        label = { Text(stringResource(R.string.access_token)) },
        singleLine = true,
        enabled = !checking,
        textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { submit() }),
        isError = state is SignInState.Failed,
        supportingText = (state as? SignInState.Failed)?.let { failed -> { Text(failed.text) } },
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    stringResource(if (visible) R.string.hide_token else R.string.show_token),
                )
            }
        },
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = submit, enabled = token.isNotBlank() && !checking) {
            if (checking) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Text(stringResource(R.string.sign_in))
            }
        }
        TextButton(onClick = { vm.openUrl(NEW_TOKEN_URL) }) { Text(stringResource(R.string.create_token)) }
    }
    Text(
        stringResource(R.string.token_permissions_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SignedIn(vm: AppViewModel, account: Account) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("@${account.login}", style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Ltr))
            account.name?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
        OutlinedButton(onClick = { confirm = true }) { Text(stringResource(R.string.sign_out)) }
    }
    account.tokenExpiresAt?.let { at ->
        val date = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(at))
        val expired = at < System.currentTimeMillis()
        Text(
            stringResource(if (expired) R.string.token_expired_on else R.string.token_expires_on, date),
            style = MaterialTheme.typography.bodySmall,
            color = if (expired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (account.lacksRepoScope) {
        Text(stringResource(R.string.token_lacks_repo), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.sign_out)) },
            text = { Text(stringResource(R.string.sign_out_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    vm.signOut()
                }) { Text(stringResource(R.string.sign_out)) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
