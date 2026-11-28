from decimal import Decimal

from django.conf import settings
from django.db import models
from django.db.models import Q


class Game(models.Model):
    class Category(models.TextChoices):
        RULETA = "RULETA", "Ruleta"
        CARTAS = "CARTAS", "Cartas"
        DEPORTES = "DEPORTES", "Deportes virtuales"
        OTROS = "OTROS", "Otros"

    slug = models.SlugField(unique=True)
    title = models.CharField(max_length=80)
    is_published = models.BooleanField(default=False)
    # HU43: parámetros del catálogo administrables desde el panel.
    category = models.CharField(max_length=10, choices=Category.choices, default=Category.RULETA)
    min_bet = models.DecimalField(max_digits=12, decimal_places=2, default=10)
    max_bet = models.DecimalField(max_digits=12, decimal_places=2, default=500)
    rtp = models.DecimalField(max_digits=5, decimal_places=2, default=Decimal("97.30"))
    cover = models.FileField(upload_to="games/covers/", blank=True)
    created_at = models.DateTimeField(auto_now_add=True, null=True)
    # HU45: borrado lógico; las rondas y apuestas pasadas se conservan (PROTECT).
    deleted_at = models.DateTimeField(null=True, blank=True)
    # HU60: reglas y tabla de pagos [{bet, description, pays, probability}].
    rules = models.TextField(blank=True)
    payout_table = models.JSONField(default=list, blank=True)
    # HU61: juegos sin salas (blackjack y deportes) se enlazan con su pantalla y con las jugadas Play.kind.
    play_kind = models.CharField(max_length=12, blank=True, default="")
    play_path = models.CharField(max_length=60, blank=True, default="")
    # HU64: destacado en el carrusel del inicio (máximo 5 juegos).
    is_featured = models.BooleanField(default=False)

    @property
    def has_engine(self):
        """Solo la ruleta usa mesas; blackjack y deportes tienen su propia pantalla. El resto aún no se puede jugar."""
        return bool(self.play_kind) or self.category == self.Category.RULETA

    class Meta:
        indexes = [models.Index(fields=["is_published", "category"], name="game_published_category")]
        constraints = [
            models.CheckConstraint(condition=Q(min_bet__gt=0) & Q(max_bet__gte=models.F("min_bet")), name="game_valid_bet_limits"),
            models.CheckConstraint(condition=Q(rtp__gt=0) & Q(rtp__lte=100), name="game_valid_rtp"),
        ]


class RoomQuerySet(models.QuerySet):
    def available(self):
        return self.filter(is_active=True).filter(
            Q(game__isnull=True) | Q(game__is_published=True, game__deleted_at__isnull=True))


class Room(models.Model):
    game = models.ForeignKey(Game, on_delete=models.PROTECT, related_name="rooms", null=True, blank=True)
    objects = RoomQuerySet.as_manager()
    name = models.CharField(max_length=80)
    is_active = models.BooleanField(default=True)
    min_bet = models.DecimalField(max_digits=12, decimal_places=2, default=10)
    max_bet = models.DecimalField(max_digits=12, decimal_places=2, default=500)

    class Meta:
        db_table = "rooms"
        constraints = [models.CheckConstraint(condition=Q(min_bet__gt=0) & Q(max_bet__gte=models.F("min_bet")), name="room_valid_bet_limits")]


class GameRound(models.Model):
    class Status(models.TextChoices):
        OPEN = "OPEN", "Abierta"
        CLOSED = "CLOSED", "Cerrada"
        SETTLED = "SETTLED", "Liquidada"

    room = models.ForeignKey(Room, on_delete=models.PROTECT, related_name="rounds")
    status = models.CharField(max_length=7, choices=Status.choices, default=Status.OPEN)
    opened_at = models.DateTimeField()
    closes_at = models.DateTimeField()
    winning_number = models.PositiveSmallIntegerField(null=True, blank=True)
    settled_at = models.DateTimeField(null=True, blank=True)

    class Meta:
        db_table = "game_rounds"
        constraints = [
            models.UniqueConstraint(fields=["room"], condition=~Q(status="SETTLED"), name="one_active_round_per_room"),
            models.CheckConstraint(condition=Q(closes_at__gt=models.F("opened_at")), name="round_valid_deadline"),
            models.CheckConstraint(condition=Q(winning_number__isnull=True) | Q(winning_number__lte=36), name="round_number_range"),
            models.CheckConstraint(condition=(Q(status="SETTLED", winning_number__isnull=False, settled_at__isnull=False) | Q(status__in=["OPEN", "CLOSED"], winning_number__isnull=True, settled_at__isnull=True)), name="round_valid_result_state"),
        ]


class Bet(models.Model):
    class Kind(models.TextChoices):
        STRAIGHT_UP = "STRAIGHT_UP", "Pleno"
        COLOR = "COLOR", "Color"
        PARITY = "PARITY", "Paridad"
        DOZEN = "DOZEN", "Docena"
        COLUMN = "COLUMN", "Columna"

    user = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.PROTECT, related_name="bets")
    session = models.ForeignKey("accounts.AuthSession", null=True, blank=True, on_delete=models.SET_NULL, related_name="bets")
    repeat_operation = models.ForeignKey("RepeatOperation", null=True, blank=True, on_delete=models.PROTECT, related_name="bets")
    round = models.ForeignKey(GameRound, on_delete=models.PROTECT, related_name="bets")
    kind = models.CharField(max_length=11, choices=Kind.choices)
    selection = models.CharField(max_length=5)
    chips = models.JSONField()
    amount = models.DecimalField(max_digits=12, decimal_places=2)
    payout = models.DecimalField(max_digits=18, decimal_places=2, null=True)
    reference = models.UUIDField()
    created_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        db_table = "user_bets"
        constraints = [
            models.UniqueConstraint(fields=["user", "reference"], name="unique_user_bet_reference"),
            models.CheckConstraint(condition=Q(amount__gt=0), name="bet_positive_amount"),
            models.CheckConstraint(condition=Q(payout__isnull=True) | Q(payout__gte=0), name="bet_nonnegative_payout"),
        ]


class RoomConnection(models.Model):
    room = models.ForeignKey(Room, on_delete=models.CASCADE, related_name="connections")
    user = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.CASCADE)
    channel_name = models.CharField(max_length=255, unique=True)
    expires_at = models.DateTimeField(db_index=True)

    class Meta:
        db_table = "room_connections"


class RepeatOperation(models.Model):
    user = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.PROTECT)
    room = models.ForeignKey(Room, on_delete=models.PROTECT)
    source_round = models.ForeignKey(GameRound, on_delete=models.PROTECT, related_name="repetitions_from")
    target_round = models.ForeignKey(GameRound, on_delete=models.PROTECT, related_name="repetitions_to")
    reference = models.UUIDField()
    created_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        constraints = [models.UniqueConstraint(fields=["user", "reference"], name="unique_user_repeat_reference")]


class FavoriteGame(models.Model):
    """HU63: juego marcado como favorito por un jugador; se conserva entre sesiones."""
    user = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.CASCADE, related_name="favorite_games")
    game = models.ForeignKey(Game, on_delete=models.CASCADE, related_name="favorited_by")
    created_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        db_table = "favorite_games"
        constraints = [models.UniqueConstraint(fields=["user", "game"], name="unique_user_favorite_game")]
