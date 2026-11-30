"""Asistente de reportes del panel (sugerencia del profesor): el admin pregunta en lenguaje natural y
Gemini responde con los números del casino. Solo se envían cifras agregadas, nunca correos, DNI ni nombres.
Sin clave de IA, o si la IA falla, se arma un resumen con los mismos datos."""
import json
from datetime import timedelta

from django.conf import settings
from django.db.models import Q
from django.utils import timezone
from rest_framework import serializers
from rest_framework.response import Response
from rest_framework.throttling import UserRateThrottle

from accounts.models import User
from assistant.providers import ProviderError, get_provider
from .base import AdminView
from .kpis import compute_kpis
from .monitor import monitored_users
from .reports import financial_flow, games_ranking, lima_range, retention

SYSTEM_PROMPT = (
    "Eres el asistente de reportes del panel de administración de PalaceTec, un casino de práctica con créditos "
    "virtuales (CRD, sin dinero real). Respondes al administrador en español, en pocas frases y con cifras concretas. "
    "Usa solo los datos de abajo; si algo no está en ellos, dilo y sugiere qué sección del panel revisar. No inventes "
    "números. Margen = apostado - pagado. Si ves señales de juego problemático, menciónalas con tono sobrio.\n"
    "Datos actuales del casino (JSON):\n"
)
MAX_HISTORY = 10


class AdminAssistantThrottle(UserRateThrottle):
    scope = "admin_assistant"

    def get_rate(self):
        return settings.ASSISTANT_RATE_LIMIT


class HistoryItem(serializers.Serializer):
    role = serializers.ChoiceField(choices=["user", "assistant"])
    text = serializers.CharField(max_length=2000, trim_whitespace=True)


class AssistantInput(serializers.Serializer):
    message = serializers.CharField(min_length=2, max_length=500, trim_whitespace=True)
    history = HistoryItem(many=True, required=False, default=list)


def report_snapshot(now=None):
    """Foto de los reportes del panel, sin datos personales."""
    now = now or timezone.now()
    kpis = compute_kpis(now)
    flow = financial_flow(7, now)
    first, last, start, end = lima_range(7, now)
    ranking = games_ranking(start, end)
    month_first, month_last, _, _ = lima_range(30, now)
    active = retention(month_first, month_last)
    players = User.objects.filter(is_staff=False, is_superuser=False)
    monitored = monitored_users(now)
    return {
        "hoy": {key: kpis[key] for key in ("date", "online_users", "wagered_today", "paid_today", "profit_today",
                                           "wagered_yesterday", "paid_yesterday", "profit_yesterday",
                                           "wagered_change_pct", "paid_change_pct", "profit_change_pct")},
        "ultimos_7_dias": {"desde": flow["from"], "hasta": flow["to"], "totales": flow["totals"],
                           "por_dia": flow["days"]},
        "ranking_juegos_7_dias": [{key: game[key] for key in ("title", "category", "active", "rounds",
                                                                "unique_players", "wagered", "share_pct")}
                                  for game in ranking["games"][:8]],
        "retencion_30_dias": {key: active[key] for key in ("mau", "average_dau", "today_dau", "dau_mau_ratio")},
        "jugadores": {"total": players.count(), "suspendidos": players.filter(is_active=False).count(),
                      "nuevos_7_dias": players.filter(created_at__gte=now - timedelta(days=7)).count()},
        "juego_responsable": {
            "con_limite_diario": monitored.filter(daily_limit__amount__isnull=False).count(),
            "autoexcluidos": monitored.filter(self_excluded_until__gt=now).count(),
            "con_alerta_de_riesgo": monitored.filter(Q(risk_alerts__gt=0) | Q(pause_until__gt=now)).count(),
        },
    }


def summary_reply(message, data):
    """Respuesta sin IA: elige el bloque de datos según las palabras de la pregunta."""
    text = message.lower()
    hoy, semana = data["hoy"], data["ultimos_7_dias"]["totales"]
    ranking, responsable = data["ranking_juegos_7_dias"], data["juego_responsable"]
    jugadores, retencion = data["jugadores"], data["retencion_30_dias"]
    parts = []
    if any(word in text for word in ("gan", "margen", "apost", "pag", "dinero", "credito", "crédito", "ingres")):
        parts.append(f"Hoy se apostaron {hoy['wagered_today']} CRD, se pagaron {hoy['paid_today']} CRD y el margen es "
                     f"{hoy['profit_today']} CRD (ayer fue {hoy['profit_yesterday']} CRD). En los últimos 7 días el "
                     f"margen suma {semana['net_margin']} CRD sobre {semana['wagered']} CRD apostados.")
    if any(word in text for word in ("juego", "popular", "ranking", "jugad", "ruleta", "blackjack", "deporte")):
        top = [game for game in ranking if game["rounds"]][:3]
        if top:
            parts.append("Juegos más jugados en 7 días: " + "; ".join(
                f"{game['title']} ({game['rounds']} rondas, {game['unique_players']} jugadores, {game['share_pct']} % de lo apostado)"
                for game in top) + ".")
        else:
            parts.append("En los últimos 7 días no hay rondas jugadas.")
    if any(word in text for word in ("riesgo", "responsable", "autoexclu", "limite", "límite", "alerta", "adicci", "ludop")):
        parts.append(f"Juego responsable: {responsable['con_limite_diario']} jugadores con límite diario, "
                     f"{responsable['autoexcluidos']} autoexcluidos y {responsable['con_alerta_de_riesgo']} con alerta "
                     "de riesgo. El detalle está en la sección Juego responsable.")
    if any(word in text for word in ("usuario", "jugador", "registr", "nuevo", "activo", "retenci", "conect")):
        parts.append(f"Hay {jugadores['total']} jugadores ({jugadores['nuevos_7_dias']} nuevos esta semana y "
                     f"{jugadores['suspendidos']} suspendidos). Ahora hay {hoy['online_users']} conectados; en 30 días "
                     f"jugaron {retencion['mau']} distintos (DAU/MAU {retencion['dau_mau_ratio']} %).")
    if not parts:
        parts.append(f"Resumen: hoy el margen es {hoy['profit_today']} CRD con {hoy['online_users']} jugadores "
                     f"conectados; en 7 días el margen suma {semana['net_margin']} CRD. Hay "
                     f"{responsable['con_alerta_de_riesgo']} jugadores con alerta de riesgo. Puedes preguntarme por "
                     "ganancias, juegos más jugados, usuarios o juego responsable.")
    return " ".join(parts)


class AdminAssistantView(AdminView):
    def get_throttles(self):
        return [AdminAssistantThrottle()]

    def post(self, request):
        data = AssistantInput(data=request.data)
        data.is_valid(raise_exception=True)
        message = data.validated_data["message"]
        history = [("ASSISTANT" if item["role"] == "assistant" else "USER", item["text"])
                   for item in data.validated_data["history"][-MAX_HISTORY:]]
        snapshot = report_snapshot()
        provider = get_provider()
        reply, source = "", "resumen"
        if provider:
            try:
                reply = provider.complete(SYSTEM_PROMPT + json.dumps(snapshot, ensure_ascii=False), history, message)
                source = provider.name
            except ProviderError:
                reply = ""
        if not reply:
            reply, source = summary_reply(message, snapshot), "resumen"
        return Response({"reply": reply, "source": source, "generated_at": timezone.now().isoformat()})
