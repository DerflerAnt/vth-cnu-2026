# UML Activity Diagram — Потік фіксації матчу (`POST /api/v1/matches/submit`)

## 1. Огляд міжсервісної взаємодії та патерна Saga

Операція фіксації результату матчу (`POST /api/v1/matches/submit`) охоплює **5 компонентів** із ізольованими базами даних (*Database-per-Service*):

1. **`Frontend SPA (Client)`** (`frontend/src/main.js`) — HATEOAS/HAL-клієнт, який відправляє форму матчу за гіперпосиланням `_links.submit_match` (із `AbortSignal.timeout(30000)` у `apiFetch`), перевіряє відповідь через `isValidMatchResult()` і після успіху виконує `Re-GET` ростеру (`loadRoster()`).
2. **`match-analytics-service`** (`MatchController.submitMatch`) — оркестратор процесу (*Orchestration-based Saga*), що координує перевірку стану ростеру, розрахунок рейтингу, архівацію ростеру та локальну SQL-транзакцію.
3. **`roster-service`** (`JwtAuthenticationFilter` + `RosterController` + агрегат `Roster`) — керує життєвим циклом ростеру (`DRAFT -> LOCKED -> ARCHIVED`) у власній БД `roster_db`.
4. **`rank-calculator-service`** (`RankController` + `RatingPolicy`) — *Stateless Pure Domain Service*, що валідує статистику бою та обчислює `deltaRR` і `tierStatus`.
5. **`analytics_db`** (PostgreSQL) — реляційне сховище історії матчів (`matches` та `match_players`), куди запис виконується атомарно через `jdbi.useTransaction(...)`.

### Чому використовується компенсуюча транзакція (Saga Rollback)?
Оскільки `roster_db` та `analytics_db` фізично розділені (особливо у хмарному профілі Neon PostgreSQL), двофазний коміт (`2PC / XA`) між мікросервісами не застосовується. Замість цього реалізовано **послідовну сагу з компенсацією**:
- **Крок 1 (поза транзакцією БД):** `match-analytics-service` спочатку викликає `POST /api/v1/rosters/{id}/archive`. Якщо ростер уже заархівовано паралельним запитом (`409 Conflict`) або виникла помилка — у `analytics_db` не створюється жодного запису.
- **Крок 2 (локальна транзакція):** виконується `INSERT INTO matches` та `INSERT INTO match_players` у `analytics_db`.
- **Компенсація при збої БД:** якщо транзакція в `analytics_db` завершується винятком (`ROLLBACK`), `match-analytics-service` викликає компенсуючу дію `POST /api/v1/rosters/{id}/unarchive`, повертаючи ростер зі стану `ARCHIVED` назад у робочий стан, і віддає клієнту `500 Internal Server Error`.

---

## 2. Візуалізація потоку (Swimlanes)

![UML Activity Diagram — POST /api/v1/matches/submit](./01-matches-submit.png)

---

## 3. Зведена таблиця Guard Conditions та HTTP-статусів

| Етап потоку | Guard Condition `[умова]` | Компонент-джерело | HTTP-відповідь клієнту | Наслідок для стану системи |
|---|---|---|---|---|
| Перевірка HAL-посилання у SPA | `[відсутній _links.submit_match або NaN у статсах]` | `Frontend SPA (Client)` | Локальна помилка (без HTTP) | Показ червоної картки у `#match-result-card` |
| Перевірка заголовка авторизації | `[відсутній або порожній Authorization: Bearer]` | `match-analytics-service` | `401 Unauthorized` | Запит відхиляється до міжсервісних викликів (*fail-fast*) |
| Перевірка JWT та прав доступу | `[невалідний токен або заборонено доступ]` | `roster-service` (`JwtAuthenticationFilter`) | `401`/`403` від `roster-service` (мапиться у `400 Bad Request` в `MatchController`) | Доступ до ростеру заблоковано |
| Пошук ростеру | `[ростер не існує в roster_db -> 404]` | `roster-service` -> `match-analytics-service` | `400 Bad Request` | Повідомлення `"Roster not found for roster {id}"` |
| Перевірка статусу ростеру | `[status == ARCHIVED]` | `match-analytics-service` | `409 Conflict` | У SPA показується жовта картка `"Match Already Submitted"` |
| Перевірка статусу ростеру | `[status == DRAFT (не LOCKED)]` | `match-analytics-service` | `400 Bad Request` | Заборона фіксації матчу для незафіксованого драфту |
| Валідація статистики бою | `[roundMargin поза 1..13 або deaths > 24]` | `rank-calculator-service` | `400 Bad Request` | Відхилення неможливих ігрових показників (`IMPOSSIBLE_MATCH_STATS`) |
| Архівація ростеру (Крок 1 Саги) | `[гонка запитів: вже ARCHIVED -> 409]` | `roster-service` -> `match-analytics-service` | `409 Conflict` | Захист від дублювання матчу; `analytics_db` не модифікується |
| Запис у `analytics_db` (Крок 2 Саги) | `[SQL / Connection Exception]` | `analytics_db` -> `match-analytics-service` | `500 Internal Server Error` | `ROLLBACK` у `analytics_db` + компенсаційний `POST /api/v1/rosters/{id}/unarchive` |
| Успішне завершення | `[COMMIT OK]` | `match-analytics-service` -> `Frontend SPA` | `200 OK` (`MatchSubmissionResponse`) | Рендер `deltaRR`/`tierStatus` + `Re-GET` ростеру (`ARCHIVED PHASE`) |

---

## 4. Вихідний код діаграми (PlantUML)

```plantuml
@startuml
title UML Activity Diagram — Потік фіксації матчу (POST /api/v1/matches/submit) та компенсуюча сага

skinparam backgroundColor #FFFFFF
skinparam shadowing false
skinparam defaultFontName "Segoe UI"
skinparam defaultFontSize 12
skinparam Padding 6
skinparam ArrowColor #334155
skinparam ActivityBackgroundColor #F8FAFC
skinparam ActivityBorderColor #475569
skinparam ActivityDiamondBackgroundColor #FEF3C7
skinparam ActivityDiamondBorderColor #D97706
skinparam SwimlaneTitleBackgroundColor #0F172A
skinparam SwimlaneTitleFontColor #F8FAFC
skinparam SwimlaneTitleFontSize 13
skinparam SwimlaneBorderColor #94A3B8

|Frontend SPA (Client)|
|match-analytics-service|
|roster-service|
|rank-calculator-service|
|analytics_db|

|Frontend SPA (Client)|
start
:Користувач заповнює форму матчу\n(#match-form: outcome, roundMargin,\nkills, deaths, assists, combatScore);

if ([наявний _links.submit_match\nта числові статси валідні?]) then ([ні])
  |Frontend SPA (Client)|
  :Показати картку помилки у UI\n("Match Submission Failed"); <<#FEE2E2>>
  stop
else ([так])
  |Frontend SPA (Client)|
  :Викликати apiFetch(_links.submit_match)\n**POST /api/v1/matches/submit**\n(Authorization: Bearer <token>, JSON);
endif

|match-analytics-service|
:Прийняти запит у MatchController.submitMatch()\n(@ExecuteOn(BLOCKING));

if ([присутній заголовок\nAuthorization: Bearer <token>?]) then ([ні: відсутній або порожній])
  |match-analytics-service|
  :Повернути **401 Unauthorized**\n("Missing or invalid Bearer token"); <<#FEE2E2>>
  |Frontend SPA (Client)|
  :Відобразити картку помилки (401); <<#FEE2E2>>
  stop
else ([так])
  |match-analytics-service|
  :Викликати RosterServiceClient (@Retryable)\n**GET /api/v1/rosters/{id}**\n(Authorization: Bearer <token>);
endif

|roster-service|
:JwtAuthenticationFilter перевіряє\nJWT-токен та права доступу;

if ([JWT-токен валідний\nта доступ дозволено?]) then ([ні: 401 / 403])
  |roster-service|
  :Повернути **401 Unauthorized** або **403 Forbidden**\n(ErrorDto: MISSING_TOKEN / INVALID_TOKEN / FORBIDDEN); <<#FEE2E2>>
  |match-analytics-service|
  :Перехопити помилку верифікації ростеру\n-> повернути **400 Bad Request**; <<#FEE2E2>>
  |Frontend SPA (Client)|
  :Відобразити картку помилки; <<#FEE2E2>>
  stop
else ([так])
  |roster-service|
  :Завантажити агрегат Roster із roster_db;
endif

if ([ростер знайдено в roster_db?]) then ([ні: 404 Not Found])
  |roster-service|
  :Повернути **404 Not Found**\n(ErrorDto: ROSTER_NOT_FOUND); <<#FEE2E2>>
  |match-analytics-service|
  :Мапінг 404 -> **400 Bad Request**\n("Roster not found for roster {id}"); <<#FEE2E2>>
  |Frontend SPA (Client)|
  :Відобразити картку помилки (400); <<#FEE2E2>>
  stop
else ([так: 200 OK])
  |roster-service|
  :Повернути **200 OK** RosterResponse\n(status, captainId, members, _links);
endif

|match-analytics-service|
if ([Який поточний статус ростеру?]) then ([status == ARCHIVED])
  |match-analytics-service|
  :Повернути **409 Conflict**\n("Match already submitted for roster {id}"); <<#FEF3C7>>
  |Frontend SPA (Client)|
  :Відобразити попередження\n("Match Already Submitted"); <<#FEF3C7>>
  stop
elseif ([status == DRAFT (не LOCKED)]) then ([так])
  |match-analytics-service|
  :Повернути **400 Bad Request**\n("Roster must be LOCKED before match submission"); <<#FEE2E2>>
  |Frontend SPA (Client)|
  :Відобразити картку помилки (400); <<#FEE2E2>>
  stop
else ([status == LOCKED])
  |match-analytics-service|
  :Викликати RankCalculatorClient (@Retryable)\n**POST /internal/v1/calculate-rating**\n(isWin, roundMargin, K/D/A, combatScore, isAfk);
endif

|rank-calculator-service|
:Валідувати RankCalculationRequest\n(@Valid та deaths <= 24);

if ([параметри матчу валідні?]) then ([ні: невалідні статси])
  |rank-calculator-service|
  :Повернути **400 Bad Request**\n(IMPOSSIBLE_MATCH_STATS / Validation); <<#FEE2E2>>
  |match-analytics-service|
  :Прокинути помилку розрахунку клієнту; <<#FEE2E2>>
  |Frontend SPA (Client)|
  :Відобразити картку помилки; <<#FEE2E2>>
  stop
else ([так])
  |rank-calculator-service|
  :Обчислити дельту через RatingPolicy\n-> повернути **200 OK** (deltaRR, tierStatus); <<#DCFCE7>>
endif

|match-analytics-service|
:**Крок 1 Саги (поза транзакцією БД):**\nВикликати RosterServiceClient (@Retryable)\n**POST /api/v1/rosters/{id}/archive**\n(Authorization: Bearer <token>);

|roster-service|
:Виконати Roster.archive();

if ([архівація успішна?]) then ([ні: вже ARCHIVED -> 409])
  |roster-service|
  :Повернути **409 Conflict**\n(ROSTER_ALREADY_ARCHIVED); <<#FEF3C7>>
  |match-analytics-service|
  :Повернути **409 Conflict** клієнту\n(захист від race condition); <<#FEF3C7>>
  |Frontend SPA (Client)|
  :Відобразити попередження\n("Match Already Submitted"); <<#FEF3C7>>
  stop
elseif ([ні: інша помилка 401/403/5xx]) then ([так])
  |roster-service|
  :Повернути помилку архівації; <<#FEE2E2>>
  |match-analytics-service|
  :Повернути **400 Bad Request**\n("Failed to archive roster {id}"); <<#FEE2E2>>
  |Frontend SPA (Client)|
  :Відобразити картку помилки (400); <<#FEE2E2>>
  stop
else ([так: 204 No Content])
  |roster-service|
  :Зберегти status = ARCHIVED у roster_db\nта повернути **204 No Content**; <<#DCFCE7>>
endif

|match-analytics-service|
:**Крок 2 Саги:** відкрити транзакцію\njdbi.useTransaction(...);

|analytics_db|
:BEGIN TRANSACTION\n1) INSERT INTO matches\n   (id, roster_id, map_name, result, round_margin)\n2) INSERT INTO match_players\n   (id, match_id, player_id, K/D/A,\n    combat_score, delta_rr, tier_status);

if ([транзакція COMMIT успішна?]) then ([ні: SQL / DB Exception])
  |analytics_db|
  :ROLLBACK транзакції\nв analytics_db; <<#FEE2E2>>
  |match-analytics-service|
  :**Компенсаційний відкат Саги:**\n**POST /api/v1/rosters/{id}/unarchive**\n(Authorization: Bearer <token>); <<#FEF3C7>>
  |roster-service|
  :Виконати Roster.unarchive()\n(ARCHIVED -> DRAFT) -> **204 No Content**; <<#FEF3C7>>
  |match-analytics-service|
  :Повернути **500 Internal Server Error**\n("Failed to persist match: ..."); <<#FEE2E2>>
  |Frontend SPA (Client)|
  :Відобразити червону картку помилки (500); <<#FEE2E2>>
  stop
else ([так: COMMIT OK])
  |analytics_db|
  :COMMIT — зафіксувати матч\nта статистику гравця; <<#DCFCE7>>
endif

|match-analytics-service|
:Повернути **200 OK** MatchSubmissionResponse\n(matchId, deltaRR, tierStatus); <<#DCFCE7>>

|Frontend SPA (Client)|
:Перевірити isValidMatchResult(data)\nта показати зелену картку (+/-deltaRR, tierStatus); <<#DCFCE7>>
:Оновити стан ростеру (loadRoster() / Re-GET)\n**GET /api/v1/rosters/{id}**;

|roster-service|
:Повернути **200 OK** RosterResponse\n(status = ARCHIVED, _links.unarchive);

|Frontend SPA (Client)|
:Оновити UI до ARCHIVED PHASE\nта відобразити кнопку UNARCHIVE ROSTER;
stop
@enduml
```
