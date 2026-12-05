package tv.krakentv.app.ui

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tv.krakentv.app.R
import tv.krakentv.app.data.ImportFailure
import tv.krakentv.app.data.ImportProgress
import tv.krakentv.app.data.ImportResult
import tv.krakentv.app.data.SourceRepository
import tv.krakentv.app.theme.AppColor
import tv.krakentv.app.theme.AppLayout
import tv.krakentv.app.theme.AppSpace
import tv.krakentv.core.UrlCheck
import tv.krakentv.core.UrlInput
import tv.krakentv.core.Xtream
import tv.krakentv.core.XtreamInput
import java.text.NumberFormat

enum class SourceMode { M3u, Xtream }

sealed interface AddSourceError {
    data object ServerMissing : AddSourceError
    data object ServerBad : AddSourceError
    data object UserMissing : AddSourceError
    data object PasswordMissing : AddSourceError
    data object UrlEmpty : AddSourceError
    data object UrlNotHttp : AddSourceError
    data object UrlIncomplete : AddSourceError
    data class Import(val reason: ImportFailure.Reason, val httpCode: Int?) : AddSourceError
}

data class AddSourceUiState(
    val name: String = "",
    val url: String = "",
    val mode: SourceMode = SourceMode.M3u,
    val server: String = "",
    val username: String = "",
    val password: String = "",
    val busy: Boolean = false,
    val progress: ImportProgress? = null,
    val error: AddSourceError? = null,
    val added: ImportResult? = null,
)

class AddSourceViewModel(private val repository: SourceRepository) : ViewModel() {
    private val _state = MutableStateFlow(AddSourceUiState())
    val state: StateFlow<AddSourceUiState> = _state.asStateFlow()
    private var job: Job? = null

    fun onName(value: String) = _state.update { it.copy(name = value.take(80)) }

    fun onUrl(value: String) = _state.update { it.copy(url = value, error = null) }

    fun onMode(mode: SourceMode) {
        if (!_state.value.busy) _state.update { it.copy(mode = mode, error = null) }
    }

    fun onServer(value: String) = _state.update { it.copy(server = value, error = null) }
    fun onUsername(value: String) = _state.update { it.copy(username = value, error = null) }
    fun onPassword(value: String) = _state.update { it.copy(password = value, error = null) }

    fun submit(defaultName: String) {
        if (_state.value.busy) return
        if (_state.value.mode == SourceMode.Xtream) return submitXtream(defaultName)
        when (val check = UrlInput.check(_state.value.url)) {
            UrlCheck.Empty -> fail(AddSourceError.UrlEmpty)
            UrlCheck.NotHttp -> fail(AddSourceError.UrlNotHttp)
            UrlCheck.NoHost -> fail(AddSourceError.UrlIncomplete)
            is UrlCheck.Ok -> startImport(_state.value.name.ifBlank { defaultName }, check.url)
        }
    }

    private fun submitXtream(defaultName: String) {
        val st = _state.value
        when (val check = Xtream.checkInput(st.server, st.username, st.password)) {
            XtreamInput.MissingServer -> fail(AddSourceError.ServerMissing)
            XtreamInput.BadServer -> fail(AddSourceError.ServerBad)
            XtreamInput.MissingUser -> fail(AddSourceError.UserMissing)
            XtreamInput.MissingPassword -> fail(AddSourceError.PasswordMissing)
            is XtreamInput.Ok -> runImport {
                repository.addXtreamSource(
                    st.name.ifBlank { defaultName }, check.server, check.username, check.password, ::report,
                )
            }
        }
    }

    private fun report(progress: ImportProgress) = _state.update { it.copy(progress = progress) }

    fun cancel() {
        job?.cancel()
    }

    private fun fail(error: AddSourceError) = _state.update { it.copy(error = error) }

    private fun startImport(name: String, url: String) =
        runImport { repository.addM3uSource(name, url, ::report) }

    private fun runImport(work: suspend () -> ImportResult) {
        _state.update { it.copy(busy = true, error = null, progress = null) }
        job = viewModelScope.launch {
            try {
                val result = work()
                _state.update { it.copy(busy = false, progress = null, added = result) }
            } catch (e: CancellationException) {
                _state.update { it.copy(busy = false, progress = null) }
                throw e
            } catch (e: ImportFailure) {
                _state.update {
                    it.copy(busy = false, progress = null, error = AddSourceError.Import(e.reason, e.httpCode))
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        busy = false,
                        progress = null,
                        error = AddSourceError.Import(ImportFailure.Reason.Unknown, null),
                    )
                }
            }
        }
    }
}

/** S03: add an M3U playlist by address. */
@Composable
fun AddSourceScreen(
    viewModel: AddSourceViewModel,
    onAdded: (ImportResult) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val defaultName = stringResource(R.string.add_name_default)

    LaunchedEffect(state.added) {
        state.added?.let(onAdded)
    }

    val urlCheck = UrlInput.check(state.url)
    val insecure = urlCheck is UrlCheck.Ok && !urlCheck.encrypted
    val urlError = when (state.error) {
        AddSourceError.UrlEmpty -> stringResource(R.string.add_err_empty)
        AddSourceError.UrlNotHttp -> stringResource(R.string.add_err_not_http)
        AddSourceError.UrlIncomplete -> stringResource(R.string.add_err_incomplete)
        else -> null
    }
    val serverError = when (state.error) {
        AddSourceError.ServerMissing -> stringResource(R.string.add_err_server_missing)
        AddSourceError.ServerBad -> stringResource(R.string.add_err_server_bad)
        else -> null
    }
    val userError = if (state.error == AddSourceError.UserMissing) stringResource(R.string.add_err_user) else null
    val passError = if (state.error == AddSourceError.PasswordMissing) stringResource(R.string.add_err_pass) else null
    val xtream = state.mode == SourceMode.Xtream
    val importError = (state.error as? AddSourceError.Import)?.let { importErrorText(it) }

    ScreenFrame {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .imePadding()
                .widthIn(max = 560.dp)
                .padding(vertical = AppSpace.s5),
            verticalArrangement = Arrangement.spacedBy(AppSpace.s4),
        ) {
            Text(stringResource(R.string.add_title), style = MaterialTheme.typography.headlineMedium)
            Text(
                stringResource(if (xtream) R.string.add_intro_xtream else R.string.add_intro),
                style = MaterialTheme.typography.bodyLarge,
                color = AppColor.textMuted,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(AppSpace.s2)) {
                ModeChip(stringResource(R.string.add_mode_m3u), !xtream, !state.busy) { viewModel.onMode(SourceMode.M3u) }
                ModeChip(stringResource(R.string.add_mode_xtream), xtream, !state.busy) { viewModel.onMode(SourceMode.Xtream) }
            }

            OutlinedTextField(
                value = state.name,
                onValueChange = viewModel::onName,
                label = { Text(stringResource(R.string.add_name_label)) },
                placeholder = { Text(defaultName) },
                singleLine = true,
                enabled = !state.busy,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth().focusRing(),
            )

            if (xtream) {
                OutlinedTextField(
                    value = state.server,
                    onValueChange = viewModel::onServer,
                    label = { Text(stringResource(R.string.add_server_label)) },
                    placeholder = { Text("http://") },
                    singleLine = true,
                    enabled = !state.busy,
                    isError = serverError != null,
                    supportingText = serverError?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth().focusRing(),
                )
                OutlinedTextField(
                    value = state.username,
                    onValueChange = viewModel::onUsername,
                    label = { Text(stringResource(R.string.add_user_label)) },
                    singleLine = true,
                    enabled = !state.busy,
                    isError = userError != null,
                    supportingText = userError?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth().focusRing(),
                )
                OutlinedTextField(
                    value = state.password,
                    onValueChange = viewModel::onPassword,
                    label = { Text(stringResource(R.string.add_pass_label)) },
                    singleLine = true,
                    enabled = !state.busy,
                    isError = passError != null,
                    supportingText = passError?.let { { Text(it) } },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                        autoCorrectEnabled = false,
                    ),
                    keyboardActions = KeyboardActions(onDone = { viewModel.submit(defaultName) }),
                    modifier = Modifier.fillMaxWidth().focusRing(),
                )
            } else {
                OutlinedTextField(
                    value = state.url,
                    onValueChange = viewModel::onUrl,
                    label = { Text(stringResource(R.string.add_url_label)) },
                    placeholder = { Text("https://") },
                    singleLine = true,
                    enabled = !state.busy,
                    isError = urlError != null,
                    supportingText = urlError?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { viewModel.submit(defaultName) }),
                    modifier = Modifier.fillMaxWidth().focusRing(),
                )

            }

            if (insecure && !xtream) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, contentDescription = null, tint = AppColor.warning)
                    Spacer(Modifier.size(AppSpace.s2))
                    Text(
                        stringResource(R.string.add_insecure),
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppColor.warning,
                    )
                }
            }

            Button(
                onClick = { viewModel.submit(defaultName) },
                enabled = !state.busy,
                modifier = Modifier.heightIn(min = AppLayout.touchTargetMin).focusRing(),
            ) { Text(stringResource(if (xtream) R.string.add_button_xtream else R.string.add_button)) }

            if (state.busy) {
                val progressText = progressText(state.progress)
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(progressText, style = MaterialTheme.typography.bodyMedium, color = AppColor.textMuted)
                TextButton(
                    onClick = viewModel::cancel,
                    modifier = Modifier.heightIn(min = AppLayout.touchTargetMin).focusRing(),
                ) { Text(stringResource(R.string.add_cancel)) }
            }

            if (importError != null) {
                Text(importError, style = MaterialTheme.typography.bodyLarge, color = AppColor.danger)
            }
        }
    }
}

@Composable
private fun progressText(progress: ImportProgress?): String {
    val context = LocalContext.current
    return when (progress) {
        null -> stringResource(R.string.add_phase_start)
        is ImportProgress.Downloading ->
            stringResource(R.string.add_phase_download, Formatter.formatShortFileSize(context, progress.bytes))
        is ImportProgress.Importing ->
            stringResource(R.string.add_phase_import, NumberFormat.getInstance().format(progress.channels))
    }
}

@Composable
private fun importErrorText(error: AddSourceError.Import): String = when (error.reason) {
    ImportFailure.Reason.Network -> stringResource(R.string.err_network)
    ImportFailure.Reason.Http -> stringResource(R.string.err_http, error.httpCode ?: 0)
    ImportFailure.Reason.Auth -> stringResource(R.string.err_auth)
    ImportFailure.Reason.EmptyPlaylist -> stringResource(R.string.err_empty_playlist)
    ImportFailure.Reason.TooBig -> stringResource(R.string.err_too_big)
    ImportFailure.Reason.Storage -> stringResource(R.string.err_storage)
    ImportFailure.Reason.InvalidUrl -> stringResource(R.string.err_invalid_url)
    ImportFailure.Reason.Unknown -> stringResource(R.string.err_unknown)
}

@Composable
private fun ModeChip(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
        modifier = Modifier.heightIn(min = AppLayout.touchTargetMin).focusRing(),
    )
}
