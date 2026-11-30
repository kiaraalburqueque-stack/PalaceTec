package com.tecsup.palacetec.data.remote

import com.google.gson.annotations.SerializedName

/** hand es null si el jugador todavía no jugó blackjack. */
data class HandResponse(val hand: BlackjackHand?)

/** Cartas como "A_S" o "10_H"; mientras la mano sigue activa, dealer solo trae la carta descubierta. */
data class BlackjackHand(
    val id: Long,
    val amount: String,
    val player: List<String>,
    val dealer: List<String>,
    @SerializedName("dealer_hidden") val dealerHidden: Boolean,
    @SerializedName("player_score") val playerScore: Int,
    @SerializedName("dealer_score") val dealerScore: Int,
    val active: Boolean,
    val revision: Int,
    /** BLACKJACK, WON, PUSH o LOST cuando la mano terminó. */
    val outcome: String?,
    val payout: String?,
)

/** reference evita cobrar dos veces si se reintenta la misma jugada. */
data class StakeBody(val amount: String, val reference: String)

/** action: hit o stand. */
data class BlackjackAction(val action: String, val revision: Int)

data class SportEvents(
    val simulation: Boolean,
    @SerializedName("server_time") val serverTime: String,
    val events: List<SportEvent>,
)

/** phase: OPEN, LIVE o SETTLED. odds trae HOME, DRAW y AWAY. */
data class SportEvent(
    val id: Long,
    val home: String,
    val away: String,
    @SerializedName("starts_at") val startsAt: String,
    @SerializedName("ends_at") val endsAt: String,
    val phase: String,
    val odds: Map<String, String>,
    val score: List<Int>?,
)

data class SportTicket(
    val id: Long,
    @SerializedName("event_id") val eventId: Long,
    val description: String,
    val selection: String,
    val odds: String,
    val amount: String,
    val payout: String?,
    @SerializedName("created_at") val createdAt: String,
    @SerializedName("settled_at") val settledAt: String?,
)

data class SportTicketRequest(
    @SerializedName("event_id") val eventId: Long,
    val selection: String,
    @SerializedName("quoted_odds") val quotedOdds: String,
    val amount: String,
    val reference: String,
)
