package com.tecsup.palacetec.data.repository

import com.tecsup.palacetec.data.analytics.AnalyticsTracker
import com.tecsup.palacetec.data.remote.BlackjackAction
import com.tecsup.palacetec.data.remote.BlackjackHand
import com.tecsup.palacetec.data.remote.PalaceTecApi
import com.tecsup.palacetec.data.remote.SportEvents
import com.tecsup.palacetec.data.remote.SportTicket
import com.tecsup.palacetec.data.remote.SportTicketRequest
import com.tecsup.palacetec.data.remote.StakeBody
import com.tecsup.palacetec.data.remote.apiCall

/** Blackjack y deportes virtuales, los juegos que no usan salas. */
class CasinoRepository(private val api: PalaceTecApi, private val analytics: AnalyticsTracker) {

    suspend fun hand(): BlackjackHand? = apiCall { api.blackjack() }.hand

    suspend fun deal(request: StakeBody): BlackjackHand? {
        val hand = apiCall { api.startBlackjack(request) }.hand
        analytics.placeBet(request.amount.toBigDecimal(), "blackjack")
        return hand
    }

    suspend fun act(handId: Long, hit: Boolean, revision: Int): BlackjackHand? =
        apiCall { api.blackjackAction(handId, BlackjackAction(if (hit) "hit" else "stand", revision)) }.hand

    suspend fun events(): SportEvents = apiCall { api.sportEvents() }

    suspend fun tickets(): List<SportTicket> = apiCall { api.sportTickets() }

    suspend fun place(request: SportTicketRequest): SportTicket {
        val ticket = apiCall { api.placeSportTicket(request) }
        analytics.placeBet(request.amount.toBigDecimal(), "deportes")
        return ticket
    }
}
