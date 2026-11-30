# PalaceTec

Casino en línea con créditos virtuales (no se usa dinero real) pensado alrededor del juego responsable.
Proyecto integrador de Tecsup, 4.º ciclo.

Equipo: Kiara Alburqueque (Scrum Master / Backend) y Sebastián Espíritu (Frontend / Tester).

## Qué hace

- **Jugador (web y app Android):** registro e inicio de sesión, billetera de créditos, ruleta europea en tiempo
  real, blackjack, deportes virtuales, historial con exportación a Excel y PDF, estadísticas, notificaciones,
  perfil y un asistente con IA (Gemini) que explica reglas y nunca da "estrategias para ganar".
- **Juego responsable:** límite diario, avisos al acercarse al límite, pausa, autoexclusión y bloqueo automático
  cuando se detecta una racha de pérdidas que sube. El aviso "No fui yo" permite cortar una sesión sospechosa.
- **Administración:** dashboard con indicadores, usuarios y sanciones, catálogo de juegos y salas, monitor de juego
  responsable, ranking de juegos, retención, auditoría de transacciones y acciones, promociones, informe Excel y un
  asistente con IA que responde preguntas sobre los reportes.

## Arquitectura

| Módulo | Frontend | Backend |
| --- | --- | --- |
| Administración | React + Vite (`administracion/frontend-web`, puerto 5174) | Django 6 + DRF + Channels (`administracion/backend`, puerto 8000) |
| Jugador | React + Vite (`usuario/frontend-web`, puerto 5173) y app Kotlin (`usuario/movil`) | Spring Boot 3.5 / Java 21 (`usuario/backend`, puerto 8080) |

Los dos backends usan **una sola base PostgreSQL** (`palacetec`). Django es el dueño del esquema: crea las tablas
con sus migraciones y Spring las valida (`ddl-auto=validate`). El esquema completo está en
[database/schema.sql](database/schema.sql).

```
React admin ──► Django ──┐
                         ├──► PostgreSQL (palacetec)
React jugador ─┐         │
App Kotlin ────┴► Spring ┘
```

Puntos importantes:

- `runroulette` (comando de Django) es el reloj del casino: abre, cierra y liquida las rondas de ruleta, los
  eventos deportivos y las manos de blackjack abandonadas. Spring lee esos resultados de la base.
- La ruleta en vivo usa WebSockets en Spring (`ws/roulette/<sala>/` y `ws/notifications/`).
- Seguridad: JWT en cookie HttpOnly con CSRF en la web y token Bearer en el móvil. Las contraseñas usan el mismo
  hash `bcrypt_sha256` en Django y en Spring, así un usuario entra desde cualquiera de los dos.
- App móvil: Jetpack Compose, MVVM (ViewModel + StateFlow + Repository), Retrofit, DataStore para el token, Room
  para el historial sin conexión y Firebase (Analytics, Crashlytics y notificaciones push).
- Solo los juegos de categoría Ruleta abren mesas. Un juego nuevo de otra categoría sin motor propio queda como
  "Próximamente" y no aparece al jugador.

## Cómo levantar todo (Windows)

Requisitos: PostgreSQL 18, Python 3.12+, JDK 21, Node 20+ y Android Studio. No hace falta Docker.

Archivos locales que no se suben al repo (cada uno crea el suyo):

- `administracion/backend/.env`: conexión a la base (`DB_ENGINE=postgresql`, `DB_NAME`, `DB_USER`,
  `DB_PASSWORD`, `DB_HOST`, `DB_PORT`), `USE_REDIS=false` y, si se quiere IA en el admin,
  `ASSISTANT_PROVIDER=gemini`, `ASSISTANT_API_KEY` y `ASSISTANT_MODEL=gemini-3.6-flash`.
- `usuario/backend/application-local.yml`: la misma base, la clave JWT, `EXCLUSION_HMAC_KEY` (igual a la de
  Django) y la clave de Gemini.
- `usuario/movil/app/google-services.json`: el archivo de Firebase.

Una terminal por línea (Git Bash). En PowerShell las rutas van con `\` y se usa `npm.cmd` y `.\mvnw.cmd`.

```bash
# PostgreSQL, si está apagado (PowerShell como administrador): Start-Service postgresql-x64-18
cd administracion/backend && ./.venv/Scripts/python.exe manage.py migrate
cd administracion/backend && ./.venv/Scripts/python.exe manage.py runserver        # Django 8000
cd administracion/backend && ./.venv/Scripts/python.exe manage.py runroulette      # reloj del casino
cd usuario/backend && ./mvnw spring-boot:run                                        # Spring 8080 (JDK 21)
cd usuario/frontend-web && npm run dev                                              # jugador
cd administracion/frontend-web && VITE_API_BASE_URL=http://127.0.0.1:8000 npm run dev -- --host 127.0.0.1   # admin
```

Abrir el jugador en **http://localhost:5173** y el admin en **http://127.0.0.1:5174**. El admin va con
`127.0.0.1` a propósito: Django y Spring usan una cookie con el mismo nombre y, si los dos están en `localhost`,
una sesión pisa a la otra.

App móvil: abrir `usuario/movil` en Android Studio con el **Embedded JDK** como Gradle JDK, conectar el celular
por USB con la depuración activada y crear el túnel al backend:

```bash
adb reverse tcp:8080 tcp:8080
```

## Pruebas

| Parte | Comando | Base |
| --- | --- | --- |
| Django | `python manage.py test --settings=config.test_settings` | SQLite en memoria |
| Spring | `./mvnw test` | `palacetec_spring_test` |
| Web jugador | `npm test` y `npm run build` | — |
| Web admin | `npm test` y `npm run build` | — |
| De punta a punta | `npm run test:e2e:spring` (en `usuario/frontend-web`) | `palacetec_e2e` |
| Móvil | `./gradlew assembleDebug testDebugUnitTest` | — |

Las pruebas nunca escriben en la base `palacetec`.

## Más documentación

- [docs/PROYECTO_FINAL.md](docs/PROYECTO_FINAL.md): resumen del proyecto, decisiones y estado final.
- [administracion/backend/README.md](administracion/backend/README.md) y
  [usuario/backend/README.md](usuario/backend/README.md): detalle de cada backend y diferencias entre ellos.
- [database/README.md](database/README.md): cómo restaurar la base.
- `docs/SPRINT*.md`: planificación y API de cada sprint.
