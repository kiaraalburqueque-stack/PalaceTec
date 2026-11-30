# PalaceTec: resumen final del proyecto

## El problema

Los casinos en línea son entretenidos, pero también son una puerta a la ludopatía: es fácil perder la noción del
tiempo y del dinero, y casi nunca hay frenos reales. Además, muchas personas solo quieren jugar sin arriesgar
nada.

## La solución

PalaceTec es un casino que se juega con créditos virtuales, sin dinero real, y que pone el juego responsable en el
centro y no en una página escondida. En una frase: *un casino virtual que entretiene sin dinero real y protege
al jugador de la adicción con herramientas de juego responsable*.

- **Entretenimiento sin riesgo:** ruleta europea en vivo, blackjack y deportes virtuales con créditos.
- **Frenos reales:** límite diario, avisos antes de llegar al límite, pausa, autoexclusión y bloqueo automático
  cuando el sistema detecta pérdidas que van en aumento.
- **Transparencia:** historial completo, estadísticas y exportación a Excel o PDF.
- **Ayuda:** un asistente con IA (Gemini) que explica reglas y pagos, y que tiene filtros para no dar
  "estrategias para ganar" ni animar a seguir apostando.
- **Control para el casino:** un panel de administración con indicadores, monitor de jugadores en riesgo,
  auditoría y un asistente con IA que responde preguntas sobre los reportes.

## Cómo está construido

Seguimos el diagrama del curso: dos módulos y una sola base.

| | Administración | Jugador |
| --- | --- | --- |
| Frontend | React + Vite | React + Vite y app Android en Kotlin |
| Backend | Django 6 + Django REST Framework + Channels | Spring Boot 3.5 con Java 21 |
| Base | PostgreSQL 18 compartida (`palacetec`) | la misma |

**Por qué Django es dueño del esquema.** El proyecto empezó entero en Django. Cuando pasamos la API del jugador a
Spring, dejamos que las migraciones de Django siguieran creando las tablas y configuramos Spring con
`ddl-auto=validate`: si una entidad de Java no coincide con la tabla, Spring no arranca. Así hay una sola fuente
de verdad para la base.

**Migración a Spring.** Pasamos todo el REST del jugador en cuatro etapas (A1 a A4). La regla fue copiar
exactamente lo que hacía Django: mismas rutas, mismo JSON y mismos mensajes, para que la web y el móvil no notaran
el cambio. Las pocas diferencias están documentadas en `usuario/backend/README.md`, por ejemplo:

- Reusar el enlace de "No fui yo" responde 200 en vez de error.
- La exportación guarda las 5000 apuestas más recientes y evita fórmulas peligrosas dentro del Excel.
- Al asistente nunca se le envía el saldo ni el límite del jugador.
- Si la IA responde algo raro, se cae a preguntas frecuentes en vez de dar error 500.

**Tiempo real.** El comando `runroulette` de Django abre, cierra y liquida las rondas cada pocos segundos. Spring
revisa la base más o menos cada segundo y avisa a los navegadores por WebSocket (`ws/roulette/<sala>/` y
`ws/notifications/`). No usamos Redis ni Docker: para el tamaño del proyecto no hacía falta.

**Seguridad.**

- Web: JWT en una cookie HttpOnly, más protección CSRF.
- Móvil: token Bearer guardado en DataStore.
- Contraseñas con el mismo formato `bcrypt_sha256` en Django y en Spring.
- Autoexclusión firmada con una clave HMAC compartida.
- Todas las acciones del administrador quedan en un registro de auditoría.

**App móvil.**

- Jetpack Compose con Material 3, arquitectura MVVM (ViewModel, StateFlow y Repository) y Navigation Compose.
- Retrofit con Gson y OkHttp para hablar con Spring.
- Room guarda el historial para verlo sin conexión.
- Firebase: Analytics, Crashlytics y notificaciones push.
- La inyección de dependencias es manual, en la clase `PalaceTecApp`.

## Asistentes con IA

- **Jugador (Spring):** responde dudas sobre reglas, pagos y juego responsable. Bloquea pedidos de estrategias
  para ganar. Sin clave de Gemini, responde con preguntas frecuentes.
- **Administrador (Django):** lo agregamos por sugerencia del profesor en la presentación. El admin pregunta en
  lenguaje normal ("¿cómo van las ganancias de hoy?", "¿hay jugadores con alerta de riesgo?") y Gemini responde
  usando los reportes del panel: indicadores del día, flujo de 7 días, ranking de juegos, retención y juego
  responsable. Solo se le mandan cifras totales, nunca correos, DNI ni nombres. Sin clave, se arma un resumen
  automático con los mismos datos.

## Pruebas

| Parte | Pruebas |
| --- | --- |
| Django (admin y reloj del casino) | 358 |
| Spring (API del jugador) | 786 |
| Web del jugador | 146 |
| Web del administrador | 31 |
| De punta a punta (Playwright contra Spring) | registro → límite → apuestas → liquidación en vivo → notificación → historial |
| Móvil | compilación y pruebas unitarias con Gradle |

Las pruebas usan bases separadas (`palacetec_spring_test`, `palacetec_e2e` o SQLite) y nunca tocan la base
real.

## Cambios después de la presentación

- **Juegos sin motor.** Antes, cualquier juego nuevo recibía automáticamente una mesa, y como todas las mesas son
  de ruleta, un juego como baccarat terminaba funcionando como ruleta. Ahora solo la categoría Ruleta abre mesa.
  Los demás juegos sin motor propio aparecen como "Próximamente" en el panel y el jugador no los ve hasta que se
  programe su juego.
- **Asistente de reportes** para el administrador (ver arriba).
- **Rediseño visual** de la web y del móvil con estilo de casino (fondo oscuro, verde y dorado), dejando el juego
  responsable siempre visible y sobrio.

## Límites conocidos y siguientes pasos

- Baccarat y otros juegos de cartas nuevos necesitan su propio motor, como blackjack, para poder jugarse.
- El tiempo real se basa en revisar la base cada segundo. Con muchos usuarios convendría usar Redis o un sistema
  de mensajes.
- La app móvil apunta a `localhost` por medio de `adb reverse`. Para publicarla haría falta desplegar el backend
  con HTTPS.

## Herramientas

Usamos IntelliJ IDEA, Android Studio y VS Code, y GitHub con ramas por módulo y pull requests. También nos
apoyamos en un asistente de código con IA (Claude Code), y las decisiones y la revisión las hicimos nosotros.
