from datetime import date, timedelta

from django.utils import timezone

from notifications.models import Notification
from .helpers import AdminTestBase


class PromocionVencimientoTests(AdminTestBase):
    url = "/api/v1/admin/promotions"

    def test_promocion_con_fecha_vence_al_terminar_ese_dia_en_lima(self):
        response = self.client.post(self.url, {"title": "Bono de diciembre", "message": "Créditos extra este mes",
                                               "valid_until": "2099-12-31"}, format="json")
        self.assertEqual(response.status_code, 201, response.data)
        promo = Notification.objects.get(user=self.player)
        self.assertEqual(promo.expires_at.isoformat(), "2100-01-01T05:00:00+00:00")
        self.as_player()
        data = self.client.get("/api/v1/notifications").data
        self.assertEqual(data["unread_count"], 1)
        self.assertEqual(data["results"][0]["expires_at"], promo.expires_at.isoformat())

    def test_promocion_vencida_ya_no_se_muestra_ni_se_cuenta(self):
        self.client.post(self.url, {"title": "Promo corta", "message": "Solo por hoy", "valid_until": None},
                         format="json")
        self.client.post(self.url, {"title": "Promo vigente", "message": "Sin vencimiento"}, format="json")
        Notification.objects.filter(title="Promo corta").update(expires_at=timezone.now() - timedelta(minutes=1))
        self.as_player()
        data = self.client.get("/api/v1/notifications").data
        self.assertEqual([item["title"] for item in data["results"]], ["Promo vigente"])
        self.assertEqual(data["unread_count"], 1)
        self.assertIsNone(data["results"][0]["expires_at"])

    def test_rechaza_una_fecha_pasada(self):
        ayer = (date.today() - timedelta(days=2)).isoformat()
        response = self.client.post(self.url, {"title": "Promo vieja", "message": "Ya pasó", "valid_until": ayer},
                                    format="json")
        self.assertEqual(response.status_code, 400)
        self.assertIn("valid_until", response.data)
        self.assertFalse(Notification.objects.exists())
