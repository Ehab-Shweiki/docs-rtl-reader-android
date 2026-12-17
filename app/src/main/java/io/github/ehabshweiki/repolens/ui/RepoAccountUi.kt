package io.github.ehabshweiki.repolens.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.ehabshweiki.repolens.AppViewModel
import io.github.ehabshweiki.repolens.R
import io.github.ehabshweiki.repolens.SettingsTab
import io.github.ehabshweiki.repolens.core.AccountBinding
import io.github.ehabshweiki.repolens.core.HostAccount
import io.github.ehabshweiki.repolens.core.HostSite
import io.github.ehabshweiki.repolens.core.RepoEntry
import java.net.URI

/** اسم الحساب في قوائم الاختيار: الموقع والاسم، و«خارج» إن رفض الموقع رمزه. */
@Composable
fun accountChoiceText(account: HostAccount): String {
    val text = "${HostSite.of(account).name}: @${account.login}"
    return if (account.signedOut) "$text (${stringResource(R.string.account_out_label)})" else text
}

/**
 * اختيار حساب لرابط يُضاف: الحسابات التي على خادمه وحدها، و«بلا حساب». [selected]: معرّف الحساب أو null.
 * لا يظهر إن لم يكن على خادم الرابط حساب.
 */
@Composable
fun AccountPicker(candidates: List<HostAccount>, selected: String?, onSelect: (String?) -> Unit) {
    if (candidates.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    val chosen = candidates.firstOrNull { it.id == selected }
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().testTag("linkAccount")) {
            Icon(Icons.Outlined.AccountCircle, null, Modifier.size(18.dp))
            Text(
                stringResource(R.string.repo_account) + ": " + (chosen?.let { accountChoiceText(it) } ?: stringResource(R.string.no_account_public)),
                Modifier.weight(1f).padding(horizontal = 8.dp),
            )
            Icon(Icons.Filled.ArrowDropDown, null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            candidates.forEach { a ->
                DropdownMenuItem(text = { Text(accountChoiceText(a)) }, onClick = { open = false; onSelect(a.id) })
            }
            DropdownMenuItem(text = { Text(stringResource(R.string.no_account_public)) }, onClick = { open = false; onSelect(null) })
        }
    }
}

/** خادم الرابط [url] كما يُعرض للمستخدم. */
private fun hostOf(url: String): String = runCatching { URI(url).host }.getOrNull() ?: url.substringBefore('/')

/**
 * نافذة حساب المستودع [entry]: يُختار له حساب من الحسابات التي على خادم رابطه، أو لا حساب. لا يُرسَل لمستودع
 * إلا رمز حسابه، ولا يُرسَل إلا إلى خادم حسابه.
 */
@Composable
fun RepoAccountDialog(vm: AppViewModel, entry: RepoEntry, accounts: List<HostAccount>, onDismiss: () -> Unit) {
    val candidates = AccountBinding.candidates(accounts, entry.url)
    var chosen by rememberSaveable(entry.id) { mutableStateOf(AccountBinding.of(accounts, entry)?.id) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.repo_account_title, entry.name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (candidates.isEmpty()) {
                    Text(stringResource(R.string.no_accounts_for_host, hostOf(entry.url)), style = MaterialTheme.typography.bodyMedium)
                } else {
                    (candidates.map { it.id } + listOf<String?>(null)).forEach { id ->
                        val account = candidates.firstOrNull { it.id == id }
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .selectable(selected = chosen == id, role = Role.RadioButton) { chosen = id }
                                .testTag("pick:${account?.login ?: "none"}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = chosen == id, onClick = null)
                            Text(
                                account?.let { accountChoiceText(it) } ?: stringResource(R.string.no_account_public),
                                Modifier.padding(start = 8.dp),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                    Text(
                        stringResource(R.string.repo_account_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            if (candidates.isEmpty()) {
                TextButton(onClick = { onDismiss(); vm.openSettings(SettingsTab.ACCOUNT) }) { Text(stringResource(R.string.add_account)) }
            } else {
                TextButton(onClick = { vm.setRepoAccount(entry.id, chosen); onDismiss() }, modifier = Modifier.testTag("pickAccount")) {
                    Text(stringResource(R.string.use_account))
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** النافذة التي يطلبها النموذج حين يحتاج مستودع حساباً ([AppViewModel.chooseAccountFor]). */
@Composable
fun RepoAccountRequest(vm: AppViewModel, repoId: String?, repos: List<RepoEntry>, accounts: List<HostAccount>) {
    val entry = repoId?.let { id -> repos.firstOrNull { it.id == id } } ?: return
    RepoAccountDialog(vm, entry, accounts) { vm.chooseAccountFor.value = null }
}
