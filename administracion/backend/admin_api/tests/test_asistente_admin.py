import json
from unittest.mock import patch

from django.core.cache import cache
from django.test import override_settings

from assistant.providers import ProviderError
from .helpers import AdminTestBase, make_user


class AsistenteAdminTests(AdminTestBase):
    url = "/api/v1/admin/assistant"

    def setUp(self):
        super().setUp()
        cache.clear()

    @override_settings(ASSISTANT_PROVIDER="faq", ASSISTANT_API_KEY="")
    def test_sin_clave_responde_con_el_resumen_de_los_reportes(self):
        make_user("nuevo@palacetec.pe", "30000000")
        response = self.client.post(self.url, {"message": "¿cuántos jugadores nuevos hay?"}, format="json")
        self.assertEqual(response.status_code, 200, response.data)
        self.assertEqual(response.data["source"], "resumen")
        self.assertIn("2 jugadores (2 nuevos esta semana", response.data["reply"])

    @override_settings(ASSISTANT_PROVIDER="faq", ASSISTANT_API_KEY="")
    def test_pregunta_general_da_un_resumen(self):
        reply = self.client.post(self.url, {"message": "hola"}, format="json").data["reply"]
        self.assertIn("margen", reply)

    @override_settings(ASSISTANT_PROVIDER="gemini", ASSISTANT_API_KEY="clave-de-prueba")
    def test_con_gemini_envia_solo_datos_agregados(self):
        with patch("assistant.providers.GeminiProvider.complete", return_value="Todo en orden.") as complete:
            response = self.client.post(self.url, {"message": "¿cómo vamos hoy?",
                                                   "history": [{"role": "user", "text": "hola"},
                                                               {"role": "assistant", "text": "¿En qué te ayudo?"}]},
                                        format="json")
        self.assertEqual(response.data, {**response.data, "reply": "Todo en orden.", "source": "gemini"})
        system, history, message = complete.call_args.args
        self.assertEqual(history, [("USER", "hola"), ("ASSISTANT", "¿En qué te ayudo?")])
        snapshot = json.loads(system.split("(JSON):\n", 1)[1])
        self.assertEqual(snapshot["jugadores"]["total"], 1)
        self.assertNotIn("jugador@palacetec.pe", system)
        self.assertNotIn("20000000", system)

    @override_settings(ASSISTANT_PROVIDER="gemini", ASSISTANT_API_KEY="clave-de-prueba")
    def test_si_gemini_falla_no_da_error(self):
        with patch("assistant.providers.GeminiProvider.complete", side_effect=ProviderError("sin red")):
            response = self.client.post(self.url, {"message": "riesgo"}, format="json")
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.data["source"], "resumen")
        self.assertIn("alerta de riesgo", response.data["reply"])

    def test_valida_el_mensaje_y_solo_admins(self):
        self.assertEqual(self.client.post(self.url, {"message": ""}, format="json").status_code, 400)
        self.as_player()
        self.assertEqual(self.client.post(self.url, {"message": "hola"}, format="json").status_code, 403)
