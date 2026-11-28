from roulette.models import Game, Room
from .helpers import AdminTestBase


class JuegoSinMotorTests(AdminTestBase):
    url = "/api/v1/admin/games"

    def payload(self, **changes):
        return {"title": "Baccarat", "slug": "baccarat", "category": "CARTAS",
                "min_bet": "10.00", "max_bet": "500.00", "rtp": "98.90", **changes}

    def test_juego_de_cartas_nuevo_no_abre_mesa_de_ruleta(self):
        response = self.client.post(self.url, self.payload(), format="json")
        self.assertEqual(response.status_code, 201, response.data)
        self.assertFalse(response.data["has_engine"])
        self.assertEqual(response.data["rooms"], 0)
        game = Game.objects.get(slug="baccarat")
        self.assertEqual(game.rules, "")
        self.assertFalse(Room.objects.filter(game=game).exists())
        self.as_player()
        slugs = [item["slug"] for item in self.client.get("/api/v1/games").data]
        self.assertNotIn("baccarat", slugs)

    def test_ruleta_nueva_si_abre_su_mesa(self):
        response = self.client.post(self.url, self.payload(title="Ruleta VIP", slug="ruleta-vip", category="RULETA"), format="json")
        self.assertEqual(response.status_code, 201, response.data)
        self.assertTrue(response.data["has_engine"])
        self.assertEqual(Room.objects.filter(game__slug="ruleta-vip", is_active=True).count(), 1)

    def test_pasar_a_cartas_cierra_la_mesa_y_volver_a_ruleta_la_reabre(self):
        created = self.client.post(self.url, self.payload(category="RULETA"), format="json").data
        detail = f"{self.url}/{created['id']}"
        response = self.client.put(detail, {"category": "CARTAS"}, format="json")
        self.assertEqual(response.status_code, 200, response.data)
        self.assertFalse(Room.objects.filter(game_id=created["id"], is_active=True).exists())
        self.as_player()
        self.assertNotIn("baccarat", [item["slug"] for item in self.client.get("/api/v1/games").data])
        self.client.force_authenticate(self.admin)
        Room.objects.filter(game_id=created["id"]).delete()
        self.client.put(detail, {"category": "RULETA"}, format="json")
        self.assertEqual(Room.objects.filter(game_id=created["id"], is_active=True).count(), 1)

    def test_blackjack_no_recibe_mesa_aunque_cambie_de_categoria(self):
        game = Game.objects.create(slug="bj", title="Blackjack", category="CARTAS", is_published=True,
                                   play_kind="BLACKJACK", play_path="/blackjack")
        self.assertTrue(game.has_engine)
        self.client.put(f"{self.url}/{game.pk}", {"category": "RULETA"}, format="json")
        self.assertFalse(Room.objects.filter(game=game).exists())
