package com.tecsup.palacetec.ui.blackjack

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tecsup.palacetec.data.remote.ApiException
import com.tecsup.palacetec.data.remote.BlackjackHand
import com.tecsup.palacetec.data.remote.StakeBody
import com.tecsup.palacetec.data.repository.CasinoRepository
import com.tecsup.palacetec.data.repository.WalletRepository
import com.tecsup.palacetec.ui.appViewModel
import com.tecsup.palacetec.ui.components.credits
import com.tecsup.palacetec.ui.theme.Dorado
import com.tecsup.palacetec.ui.theme.Pano
import com.tecsup.palacetec.ui.theme.PanoOscuro
import com.tecsup.palacetec.ui.theme.RojoRuleta
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class BlackjackUiState(
    val loading: Boolean = true,
    val hand: BlackjackHand? = null,
    val balance: String? = null,
    val amount: String = "10",
    val busy: Boolean = false,
    val error: String? = null,
    /** Hay una mano enviada sin respuesta: se reintenta con la misma referencia. */
    val retrying: Boolean = false,
) {
    val canDeal: Boolean
        get() {
            val value = amount.toBigDecimalOrNull() ?: return false
            return !busy && hand?.active != true && value >= MIN_BET && value <= MAX_BET
        }
}

private val MIN_BET = "10".toBigDecimal()
private val MAX_BET = "500".toBigDecimal()

class BlackjackViewModel(
    private val casino: CasinoRepository,
    private val wallet: WalletRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(BlackjackUiState())
    val state: StateFlow<BlackjackUiState> = _state.asStateFlow()

    private var pending: StakeBody? = null

    fun load() {
        viewModelScope.launch {
            try {
                val hand = casino.hand()
                _state.update { it.copy(loading = false, hand = hand, error = null) }
            } catch (error: ApiException) {
                _state.update { it.copy(loading = false, error = error.message) }
            }
            refreshBalance()
        }
    }

    fun setAmount(value: String) {
        if (pending == null) _state.update { it.copy(amount = value.filter { c -> c.isDigit() || c == '.' }.take(8)) }
    }

    fun deal() {
        if (!_state.value.canDeal && pending == null) return
        val request = pending ?: StakeBody(_state.value.amount, UUID.randomUUID().toString())
        pending = request
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                val hand = casino.deal(request)
                pending = null
                _state.update { it.copy(busy = false, hand = hand, retrying = false) }
                refreshBalance()
            } catch (error: ApiException) {
                // Sin respuesta del servidor no se sabe si la mano se creó: se reintenta con la misma referencia.
                if (error.status != null) pending = null
                _state.update { it.copy(busy = false, error = error.message, retrying = pending != null) }
            }
        }
    }

    fun act(hit: Boolean) {
        val hand = _state.value.hand ?: return
        if (_state.value.busy || !hand.active) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                val updated = casino.act(hand.id, hit, hand.revision)
                _state.update { it.copy(busy = false, hand = updated) }
                if (updated?.active != true) refreshBalance()
            } catch (error: ApiException) {
                _state.update { it.copy(busy = false, error = error.message) }
            }
        }
    }

    private suspend fun refreshBalance() {
        try {
            val summary = wallet.summary()
            _state.update { it.copy(balance = summary.balance) }
        } catch (_: ApiException) {
            // El saldo se vuelve a pedir al terminar la próxima mano.
        }
    }
}

private val outcomes = mapOf(
    "BLACKJACK" to "¡Blackjack natural!",
    "WON" to "¡Ganaste la mano!",
    "PUSH" to "Empate: recuperas tu apuesta",
    "LOST" to "La banca gana esta mano",
)

@Composable
fun BlackjackScreen(
    modifier: Modifier = Modifier,
    viewModel: BlackjackViewModel = appViewModel { BlackjackViewModel(it.casinoRepository, it.walletRepository) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleStartEffect(Unit) {
        viewModel.load()
        onStopOrDispose { }
    }
    val hand = state.hand
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            "Saldo: ${credits(state.balance)} CRD",
            style = MaterialTheme.typography.titleMedium, color = Dorado,
        )
        Card(
            colors = CardDefaults.cardColors(containerColor = PanoOscuro),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val dealerScore = hand?.let { "${it.dealerScore}${if (it.dealerHidden) " + ?" else ""}" } ?: "—"
                Text("Banca  $dealerScore", style = MaterialTheme.typography.titleMedium, color = Color.White)
                CardsRow(hand?.dealer.orEmpty(), hidden = hand?.dealerHidden == true, empty = "La banca espera tu jugada")
                Text(
                    "Tu mano  ${hand?.playerScore ?: "—"}",
                    style = MaterialTheme.typography.titleMedium, color = Color.White,
                )
                CardsRow(hand?.player.orEmpty(), hidden = false, empty = "Tus cartas aparecerán aquí")
            }
        }
        if (hand != null && !hand.active) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, if (hand.outcome == "LOST") RojoRuleta else Dorado),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        outcomes[hand.outcome] ?: "Mano terminada",
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "Apuesta: ${credits(hand.amount)} CRD · Pago total: ${credits(hand.payout)} CRD",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (hand?.active == true) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = { viewModel.act(true) }, enabled = !state.busy, modifier = Modifier.weight(1f)) {
                    Text("Pedir carta")
                }
                OutlinedButton(onClick = { viewModel.act(false) }, enabled = !state.busy, modifier = Modifier.weight(1f)) {
                    Text("Plantarse")
                }
            }
        } else {
            OutlinedTextField(
                value = state.amount,
                onValueChange = viewModel::setAmount,
                label = { Text("Apuesta en créditos (10 a 500)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                enabled = !state.busy && !state.retrying,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = viewModel::deal,
                enabled = state.canDeal || (state.retrying && !state.busy),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    when {
                        state.busy -> "Repartiendo…"
                        state.retrying -> "Reintentar la misma mano"
                        hand == null -> "Repartir cartas"
                        else -> "Jugar otra mano"
                    },
                )
            }
        }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Text(
            "Gana quien se acerque más a 21 sin pasarse. Blackjack natural paga 3 a 2 y la banca se planta en 17. " +
                "Son créditos virtuales: cada mano es aleatoria.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CardsRow(cards: List<String>, hidden: Boolean, empty: String) {
    if (cards.isEmpty()) {
        Text(empty, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium)
        return
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        cards.forEach { PlayingCard(it) }
        if (hidden) {
            Box(
                Modifier.size(width = 56.dp, height = 80.dp)
                    .background(Pano, RoundedCornerShape(8.dp))
                    .border(2.dp, Dorado, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) { Text("♛", color = Dorado, style = MaterialTheme.typography.headlineSmall) }
        }
    }
}

@Composable
private fun PlayingCard(card: String) {
    val rank = card.substringBefore('_')
    val suit = when (card.substringAfter('_', "")) {
        "S" -> "♠"
        "H" -> "♥"
        "D" -> "♦"
        "C" -> "♣"
        else -> ""
    }
    val red = suit == "♥" || suit == "♦"
    Box(
        Modifier.size(width = 56.dp, height = 80.dp).background(Color.White, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                rank, color = if (red) RojoRuleta else Color.Black,
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            )
            Text(suit, color = if (red) RojoRuleta else Color.Black, style = MaterialTheme.typography.titleMedium)
        }
    }
}
