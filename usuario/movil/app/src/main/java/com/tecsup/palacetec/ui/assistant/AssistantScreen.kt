package com.tecsup.palacetec.ui.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tecsup.palacetec.data.remote.ApiException
import com.tecsup.palacetec.data.remote.ChatMessage
import com.tecsup.palacetec.data.repository.AssistantRepository
import com.tecsup.palacetec.ui.appViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AssistantUiState(
    val loading: Boolean = true,
    val messages: List<ChatMessage> = emptyList(),
    val reminder: String? = null,
    val text: String = "",
    val sending: Boolean = false,
    val error: String? = null,
) {
    val canSend: Boolean get() = !sending && text.trim().length in 1..MAX_MESSAGE
}

private const val MAX_MESSAGE = 500

class AssistantViewModel(private val assistant: AssistantRepository) : ViewModel() {

    private val _state = MutableStateFlow(AssistantUiState())
    val state: StateFlow<AssistantUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                val history = assistant.history()
                _state.update { it.copy(loading = false, messages = history.messages, reminder = history.reminder) }
            } catch (error: ApiException) {
                _state.update { it.copy(loading = false, error = error.message) }
            }
        }
    }

    fun setText(value: String) {
        _state.update { it.copy(text = value.take(MAX_MESSAGE)) }
    }

    fun send(message: String = _state.value.text) {
        val clean = message.trim()
        if (clean.isEmpty() || _state.value.sending) return
        _state.update { it.copy(sending = true, error = null, text = "") }
        viewModelScope.launch {
            try {
                val answer = assistant.ask(clean)
                _state.update {
                    it.copy(
                        sending = false,
                        messages = it.messages + answer.question + answer.reply,
                        reminder = answer.reminder ?: it.reminder,
                    )
                }
            } catch (error: ApiException) {
                // El texto vuelve a la caja para que el jugador no tenga que escribirlo de nuevo.
                _state.update { it.copy(sending = false, error = error.message, text = clean) }
            }
        }
    }
}

private val suggestions = listOf(
    "¿Cómo se juega la ruleta?",
    "¿Cuánto paga un pleno?",
    "¿Cómo funciona el blackjack?",
    "¿Cómo pongo un límite diario?",
)

@Composable
fun AssistantScreen(
    modifier: Modifier = Modifier,
    viewModel: AssistantViewModel = appViewModel { AssistantViewModel(it.assistantRepository) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    LaunchedEffect(state.messages.size, state.sending) {
        val last = state.messages.size + (if (state.sending) 1 else 0)
        if (last > 0) list.animateScrollToItem(last)
    }
    Column(modifier.fillMaxSize().imePadding()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = list,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    "Te explico reglas, pagos y juego responsable. No doy estrategias para ganar: " +
                        "cada resultado es aleatorio.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(state.messages, key = { it.id }) { Bubble(it) }
            if (state.sending) {
                item { Bubble(ChatMessage(-1, "ASSISTANT", "Escribiendo…", null, "")) }
            }
        }
        state.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp))
        }
        if (!state.loading && state.messages.isEmpty()) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                suggestions.forEach { AssistChip(onClick = { viewModel.send(it) }, label = { Text(it) }) }
            }
        }
        state.reminder?.let {
            Text(
                it, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = state.text,
                onValueChange = viewModel::setText,
                placeholder = { Text("Escribe tu pregunta") },
                maxLines = 3,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = { viewModel.send() }, enabled = state.canSend) { Text("Enviar") }
        }
    }
}

@Composable
private fun Bubble(message: ChatMessage) {
    val mine = message.role == "USER"
    Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Text(
            message.content,
            style = MaterialTheme.typography.bodyMedium,
            color = if (mine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .widthIn(max = 300.dp)
                .background(
                    if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                    RoundedCornerShape(14.dp),
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}
