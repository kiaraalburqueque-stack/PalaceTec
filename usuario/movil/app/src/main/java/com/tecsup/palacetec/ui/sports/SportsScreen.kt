package com.tecsup.palacetec.ui.sports

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tecsup.palacetec.data.remote.ApiException
import com.tecsup.palacetec.data.remote.SportEvent
import com.tecsup.palacetec.data.remote.SportTicket
import com.tecsup.palacetec.data.remote.SportTicketRequest
import com.tecsup.palacetec.data.repository.CasinoRepository
import com.tecsup.palacetec.data.repository.WalletRepository
import com.tecsup.palacetec.ui.appViewModel
import com.tecsup.palacetec.ui.components.credits
import com.tecsup.palacetec.ui.components.isoMillis
import com.tecsup.palacetec.ui.theme.Dorado
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

/** Selección del boleto: side es HOME, DRAW o AWAY y odds la cuota que vio el jugador. */
data class SportPick(val event: SportEvent, val side: String, val odds: String)

data class SportsUiState(
    val loading: Boolean = true,
    val events: List<SportEvent> = emptyList(),
    /** Diferencia entre el reloj del servidor y el del celular, en milisegundos. */
    val offset: Long = 0,
    val now: Long = System.currentTimeMillis(),
    val tickets: List<SportTicket> = emptyList(),
    val balance: String? = null,
    val pick: SportPick? = null,
    val amount: String = "10",
    val busy: Boolean = false,
    val retrying: Boolean = false,
    val message: String? = null,
    val error: String? = null,
) {
    fun secondsToStart(event: SportEvent): Long {
        val start = isoMillis(event.startsAt) ?: return 0
        return maxOf(0, (start - now - offset + 999) / 1000)
    }

    fun isOpen(event: SportEvent): Boolean = event.phase == "OPEN" && secondsToStart(event) > 0

    val canPlace: Boolean
        get() {
            val pick = pick ?: return false
            val value = amount.toBigDecimalOrNull() ?: return false
            val current = events.find { it.id == pick.event.id } ?: return false
            return !busy && isOpen(current) && value >= "10".toBigDecimal() && value <= "500".toBigDecimal()
        }
}

class SportsViewModel(
    private val casino: CasinoRepository,
    private val wallet: WalletRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(SportsUiState())
    val state: StateFlow<SportsUiState> = _state.asStateFlow()

    private var pollJob: Job? = null
    private var pending: SportTicketRequest? = null

    fun onVisible() {
        if (pollJob?.isActive == true) return
        pollJob = viewModelScope.launch {
            var tick = 0
            while (isActive) {
                if (tick % 3 == 0) sync()
                _state.update { it.copy(now = System.currentTimeMillis()) }
                tick++
                delay(1_000)
            }
        }
    }

    fun onHidden() {
        pollJob?.cancel()
        pollJob = null
    }

    private suspend fun sync() {
        try {
            val events = casino.events()
            val tickets = casino.tickets()
            val offset = isoMillis(events.serverTime)?.let { it - System.currentTimeMillis() } ?: 0
            _state.update { it.copy(loading = false, events = events.events, tickets = tickets, offset = offset) }
            if (_state.value.balance == null) refreshBalance()
        } catch (error: ApiException) {
            _state.update { it.copy(loading = false, error = error.message) }
        }
    }

    fun choose(event: SportEvent, side: String) {
        if (pending != null || _state.value.busy) return
        val odds = event.odds[side] ?: return
        _state.update { it.copy(pick = SportPick(event, side, odds), message = null, error = null) }
    }

    fun setAmount(value: String) {
        if (pending == null) _state.update { it.copy(amount = value.filter { c -> c.isDigit() || c == '.' }.take(8)) }
    }

    fun place() {
        val current = _state.value
        val pick = current.pick ?: return
        if (!current.canPlace && pending == null) return
        val request = pending ?: SportTicketRequest(
            pick.event.id, pick.side, pick.odds, current.amount, UUID.randomUUID().toString(),
        )
        pending = request
        _state.update { it.copy(busy = true, error = null, message = null) }
        viewModelScope.launch {
            try {
                casino.place(request)
                pending = null
                _state.update {
                    it.copy(
                        busy = false, retrying = false, pick = null,
                        message = "Boleto registrado. El resultado se liquidará automáticamente.",
                    )
                }
                val tickets = casino.tickets()
                _state.update { it.copy(tickets = tickets) }
                refreshBalance()
            } catch (error: ApiException) {
                if (error.status != null) pending = null
                _state.update { it.copy(busy = false, error = error.message, retrying = pending != null) }
            }
        }
    }

    private suspend fun refreshBalance() {
        try {
            val summary = wallet.summary()
            _state.update { it.copy(balance = summary.balance) }
        } catch (_: ApiException) {
            // Se vuelve a pedir al registrar el próximo boleto.
        }
    }
}

private val sides = listOf("HOME" to "1", "DRAW" to "X", "AWAY" to "2")

private fun sideLabel(event: SportEvent, side: String) = when (side) {
    "HOME" -> event.home
    "AWAY" -> event.away
    else -> "Empate"
}

@Composable
fun SportsScreen(
    modifier: Modifier = Modifier,
    viewModel: SportsViewModel = appViewModel { SportsViewModel(it.casinoRepository, it.walletRepository) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleStartEffect(Unit) {
        viewModel.onVisible()
        onStopOrDispose { viewModel.onHidden() }
    }
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Saldo: ${credits(state.balance)} CRD", style = MaterialTheme.typography.titleMedium, color = Dorado)
                Text(
                    "Encuentros ficticios con cuotas de demostración y resultados simulados. No son partidos reales.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        state.pick?.let { pick -> item { TicketSlip(state, pick, viewModel) } }
        state.message?.let { item { Text(it, color = MaterialTheme.colorScheme.primary) } }
        state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        if (state.loading) {
            item { Text("Cargando encuentros…") }
        } else if (state.events.isEmpty()) {
            item { Text("El calendario se prepara automáticamente. Vuelve en unos segundos.") }
        }
        items(state.events, key = { it.id }) { event -> EventCard(event, state, viewModel) }
        item { Text("Mis boletos", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
        if (state.tickets.isEmpty()) {
            item {
                Text("Tus boletos aparecerán aquí.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(state.tickets, key = { "t${it.id}" }) { ticket ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(ticket.description, style = MaterialTheme.typography.titleSmall)
                    Text(
                        "${credits(ticket.amount)} CRD · cuota ${ticket.odds}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        ticket.payout?.let { "Pago total: ${credits(it)} CRD" } ?: "Pendiente de resultado simulado",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun EventCard(event: SportEvent, state: SportsUiState, viewModel: SportsViewModel) {
    val seconds = state.secondsToStart(event)
    val open = state.isOpen(event)
    val status = when {
        event.phase == "SETTLED" -> "FINALIZADO"
        open -> "Cierra en ${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
        else -> "EN JUEGO SIMULADO"
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "LIGA PALACETEC", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                )
                Text(status, style = MaterialTheme.typography.labelMedium, color = Dorado)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(event.home, style = MaterialTheme.typography.titleSmall)
                    Text(event.away, style = MaterialTheme.typography.titleSmall)
                }
                Text(
                    event.score?.let { "${it.getOrNull(0)} – ${it.getOrNull(1)}" } ?: "VS",
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                sides.forEach { (side, short) ->
                    val selected = state.pick?.event?.id == event.id && state.pick.side == side
                    val label = "$short · ${event.odds[side] ?: "—"}"
                    if (selected) {
                        Button(onClick = {}, modifier = Modifier.weight(1f)) { Text(label) }
                    } else {
                        OutlinedButton(
                            onClick = { viewModel.choose(event, side) },
                            enabled = open && !state.busy,
                            modifier = Modifier.weight(1f),
                        ) { Text(label) }
                    }
                }
            }
        }
    }
}

@Composable
private fun TicketSlip(state: SportsUiState, pick: SportPick, viewModel: SportsViewModel) {
    val potential = (state.amount.toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO) *
        (pick.odds.toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO)
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        border = BorderStroke(1.dp, Dorado),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Tu boleto", style = MaterialTheme.typography.titleMedium)
            Text("${pick.event.home} vs ${pick.event.away}", style = MaterialTheme.typography.bodyMedium)
            Text(
                "${sideLabel(pick.event, pick.side)} · cuota ${pick.odds}",
                style = MaterialTheme.typography.titleSmall, color = Dorado,
            )
            OutlinedTextField(
                value = state.amount,
                onValueChange = viewModel::setAmount,
                label = { Text("Importe en créditos (10 a 500)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                enabled = !state.busy && !state.retrying,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "Pago total si aciertas: ${credits(potential.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString())} CRD",
                style = MaterialTheme.typography.bodySmall,
            )
            Button(
                onClick = viewModel::place,
                enabled = state.canPlace || (state.retrying && !state.busy),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    when {
                        state.busy -> "Registrando…"
                        state.retrying -> "Reintentar el mismo boleto"
                        else -> "Confirmar apuesta"
                    },
                )
            }
        }
    }
}
