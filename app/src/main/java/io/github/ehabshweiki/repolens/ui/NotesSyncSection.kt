package io.github.ehabshweiki.repolens.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ehabshweiki.repolens.AppViewModel
import io.github.ehabshweiki.repolens.R
import io.github.ehabshweiki.repolens.SettingsTab
import io.github.ehabshweiki.repolens.core.HostAccount
import io.github.ehabshweiki.repolens.core.RepoEntry
import io.github.ehabshweiki.repolens.core.WebHostKind
import io.github.ehabshweiki.repolens.core.notesKey

/** أقصر عبارة مرور تُقبل: هي وحدها تحمي الملاحظات في الـ gist. */
internal const val MIN_PASSPHRASE = 10

/**
 * تبويب «الملاحظات» في الإعدادات (P4.52): المزامنة بين أجهزة المستخدم عبر gist سرّي مشفَّر، ومشاركة ملاحظات
 * مستودع برابط، وروابط الآخرين (تُعرض للقراءة فقط وتُخفى أو تُزال).
 */
@Composable
fun NotesSyncSection(vm: AppViewModel, accounts: List<HostAccount>, repos: List<RepoEntry>) {
    val sync by vm.notesSync.collectAsStateWithLifecycle()
    val shared by vm.sharedNotes.collectAsStateWithLifecycle()
    val busy by vm.notesSyncing.collectAsStateWithLifecycle()
    val notes by vm.notes.collectAsStateWithLifecycle()
    val gitHub = accounts.filter { it.kind == WebHostKind.GITHUB && !it.signedOut }
    val account = gitHub.firstOrNull { it.id == sync.accountId } ?: gitHub.firstOrNull()

    // ── المزامنة بين أجهزة المستخدم
    Section(R.string.notes_sync_title)
    Hint(R.string.notes_sync_hint)
    if (account == null) {
        Hint(R.string.notes_no_account)
        TextButton(onClick = { vm.openSettings(SettingsTab.ACCOUNT) }) { Text(stringResource(R.string.settings_account)) }
    } else {
        if (gitHub.size > 1) {
            Text(stringResource(R.string.notes_account), style = MaterialTheme.typography.titleSmall)
            gitHub.forEach { a ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = a.id == account.id, onClick = { vm.chooseNotesAccount(a.id) })
                    Text(a.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        // رمز كلاسيكي بلا صلاحية gist: يُقال قبل أن يُرفض
        if (!account.viaApp && account.scopes != null && "gist" !in account.scopes!!) {
            Text(stringResource(R.string.notes_scope_missing), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (sync.connected && sync.accountId == account.id) {
            Text(stringResource(R.string.notes_sync_on, account.label))
            Text(
                sync.lastSync?.let { stringResource(R.string.notes_last_sync, relativeTime(it)) } ?: stringResource(R.string.notes_never_synced),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            sync.lastError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Switched(R.string.notes_sync_auto, sync.auto, hint = R.string.notes_sync_auto_hint) { vm.setNotesAuto(it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(enabled = !busy, onClick = { vm.syncNotes(manual = true) }) { Text(stringResource(R.string.notes_sync_now)) }
                TextButton(enabled = !busy, onClick = { vm.disconnectNotes() }) { Text(stringResource(R.string.notes_sync_stop)) }
                if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            }
        } else {
            var passphrase by rememberSaveable { mutableStateOf("") }
            OutlinedTextField(
                value = passphrase,
                onValueChange = { passphrase = it },
                label = { Text(stringResource(R.string.notes_passphrase)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            Hint(R.string.notes_passphrase_hint)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(enabled = !busy && passphrase.length >= MIN_PASSPHRASE, onClick = {
                    vm.connectNotes(passphrase)
                    passphrase = ""
                }) { Text(stringResource(R.string.notes_sync_enable)) }
                if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            }
        }
        Text(stringResource(R.string.notes_gists_how_title), style = MaterialTheme.typography.titleSmall)
        Hint(R.string.notes_gists_how)
    }

    // ── مشاركة ملاحظات مستودع
    HorizontalDivider()
    Section(R.string.notes_share_title)
    Hint(R.string.notes_share_hint)
    val counts = notes.groupingBy { it.repoId }.eachCount()
    val sharable = repos.filter { it.remote != null }.distinctBy { it.remote!!.notesKey }
    if (sharable.isEmpty()) Hint(R.string.notes_share_none)
    sharable.forEach { e ->
        val key = e.remote!!.notesKey
        val share = sync.shareOf(key)
        val count = repos.filter { it.remote?.notesKey == key }.sumOf { counts[it.id] ?: 0 }
        Column(Modifier.fillMaxWidth()) {
            Text(e.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                joinParts(stringResource(R.string.notes_count, count), if (share != null) stringResource(R.string.notes_shared_now) else null),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (share != null) {
                    OutlinedButton(onClick = { vm.shareRepoNotes(e.id) }) { Text(stringResource(R.string.notes_copy_link)) }
                    TextButton(enabled = !busy, onClick = { vm.stopSharing(share.gistId) }) { Text(stringResource(R.string.notes_share_stop)) }
                } else {
                    OutlinedButton(enabled = !busy && account != null && count > 0, onClick = { vm.shareRepoNotes(e.id) }) { Text(stringResource(R.string.notes_share)) }
                }
            }
        }
    }

    // ── ملاحظات الآخرين
    HorizontalDivider()
    Section(R.string.notes_others_title)
    Hint(R.string.notes_others_hint)
    var link by remember { mutableStateOf("") }
    OutlinedTextField(
        value = link,
        onValueChange = { link = it },
        label = { Text(stringResource(R.string.notes_link)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth(),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = link.isNotBlank(), onClick = { if (vm.addNotesLink(link)) link = "" }) { Text(stringResource(R.string.notes_link_add)) }
        if (sync.activeLinks().isNotEmpty()) TextButton(enabled = !busy, onClick = { vm.syncNotes(manual = true) }) { Text(stringResource(R.string.notes_links_refresh)) }
    }
    val names = repos.mapNotNull { e -> e.remote?.let { it.notesKey to e.name } }.toMap()
    sync.activeLinks().forEach { l ->
        val got = shared.firstOrNull { it.gistId == l.gistId }
        val b = got?.bundle
        Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        b?.let { stringResource(R.string.note_by, it.authorName ?: it.author ?: "?") } ?: l.gistId,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        joinParts(
                            b?.let { names[it.repo] ?: it.repo },
                            b?.let { stringResource(R.string.notes_count, it.notes.size) },
                            got?.fetchedAt?.let { relativeTime(it) },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (b != null && b.repo !in names) {
                        Text(stringResource(R.string.notes_link_no_repo), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    got?.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
                Switch(checked = !l.hidden, onCheckedChange = { vm.setLinkHidden(l.gistId, !it) })
            }
            TextButton(onClick = { vm.removeLink(l.gistId) }) { Text(stringResource(R.string.notes_link_remove)) }
        }
    }
}
