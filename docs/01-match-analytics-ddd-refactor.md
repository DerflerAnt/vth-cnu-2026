# ADR 001 — Match Analytics: рефакторинг у шарову (DDD-lite) архітектуру

**Статус:** Accepted
**Дата:** 2026-12-02
**Автор:** DerflerAnt
**Область:** `match-analytics-service` (Micronaut, JDBI, PostgreSQL), Лабораторна робота №1

---

## Контекст (Scope)

Початкова реалізація `match-analytics-service` (коміт `e11fdbd`) містила всю логіку в `MatchController`: перевірку стану ростера, виклик `rank-calculator-service`, SQL-запити та мапінг помилок. Через це:

- бізнес-правила (валідація матчу) неможливо було перевірити без HTTP і бази даних;
- зміна сховища чи формату зовнішнього API зачіпала контролер;
- компенсація при збої збереження (розархівація ростера) була змішана з HTTP-кодом.

Завдання лабораторної — розділити відповідальності, зберігши зовнішній контракт `POST /api/v1/matches/submit` та `GET /api/v1/matches/history/{playerId}` без змін.

---

## Рішення (Decision)

Сервіс розділено на три шари. Залежності спрямовані досередини: `infrastructure` → `application` → `domain`.

```
domain/          Match (aggregate), value objects, винятки, порти (gateway, repository)
application/     MatchApplicationService, SubmitMatchCommand, SubmitMatchResult
infrastructure/  rest (MatchController), client (gateways), persistence (JDBI)
```

### 1. Агрегат `Match` та value objects
- `Match` — aggregate root. Створюється лише фабрикою `Match.record(...)`, яка гарантує інваріанти: непорожня назва мапи (до 30 символів, як `matches.map_name`), `roundMargin ≥ 1`, хоча б один гравець, без дублікатів гравців.
- Ідентифікатори `MatchId`, `RosterId`, `PlayerId` — окремі типи замість «голих» `String`, щоб їх не можна було переплутати.
- Порушення інваріантів — `DomainException` з кодом (`INVALID_MAP_NAME`, `NO_PLAYERS`, ...).

### 2. Порти та адаптери
- `RosterGateway`, `RankGateway` і `MatchRepository` описані в `domain` як інтерфейси (порти).
- Реалізації лежать в `infrastructure`: `RosterServiceGateway` і `RankCalculatorGateway` обгортають HTTP-клієнти, `JdbiMatchRepository` працює з PostgreSQL через JDBI.
- Помилки зовнішніх систем перекладаються у власні винятки (`RosterGatewayException`, `RankGatewayException`, `MatchPersistenceException`), тож `application` не залежить від деталей HTTP чи SQL.

### 3. `MatchApplicationService`
Оркеструє use case `submitMatch` у такому порядку:
1. fail-fast перевірка ростера (`LOCKED`; `ARCHIVED` → конфлікт);
2. розрахунок рейтингу у зовнішньому сервісі;
3. побудова агрегату **до** побічних ефектів, щоб інваріанти перевірялися до архівації ростера;
4. архівація ростера;
5. збереження матчу; при збої — компенсація (розархівація ростера) і `MatchPersistenceException`.

### 4. Тонкий `MatchController`
Лише авторизація (`Bearer`), мапінг DTO → доменні типи, виклик сервісу та єдиний метод `toHttp(...)`, який перекладає винятки в HTTP-статуси:

| Виняток | HTTP |
|---------|------|
| `MatchAlreadySubmittedException` | 409 Conflict |
| `DomainException`, `RosterGatewayException` | 400 Bad Request |
| `RankGatewayException` | 502 Bad Gateway |
| `MatchPersistenceException` | 500 Internal Server Error |

Відсутній або некоректний `Authorization` дає 401.

---

## Дані (Data)

Схема БД (`db/migration/V1__create_analytics_schema.sql`) не змінювалась:

| Таблиця | Призначення | Ключі |
|---------|-------------|-------|
| `matches` | Матч: ростер, мапа, результат, різниця раундів | PK `id` |
| `match_players` | Статистика гравця в матчі: K/D/A, combat score, `delta_rr`, `tier_status` | PK `id`, FK `match_id` → `matches(id)` `ON DELETE CASCADE` |

### Тести (`:match-analytics-service:test`, 30 тестів)

| Рівень | Клас | Тестів |
|--------|------|--------|
| Домен | `MatchAggregateTest` | 8 |
| Application | `MatchApplicationServiceTest` (стаби портів, без Micronaut) | 10 |
| Persistence | `JdbiMatchRepositoryTest` (PostgreSQL у Testcontainers + Flyway) | 3 |
| REST | `MatchControllerTest` (`@MicronautTest`, зовнішні клієнти замінені mock) | 9 |

Пакети тестів повторюють пакети коду, який вони перевіряють.

---

## Приймальні критерії (Acceptance Criteria)

1. `./gradlew :match-analytics-service:test` завершується успішно, усі 30 тестів зелені.
2. Публічний контракт REST (шляхи, тіла запитів і відповідей) не змінився.
3. `domain` і `application` не імпортують `io.micronaut.http`, `org.jdbi` чи класи з `infrastructure`.
4. Невалідний матч (порожня мапа, `roundMargin < 1`, дублікат гравця) відхиляється до архівації ростера.
5. Збій збереження матчу розархівує ростер, і запит можна повторити.

---

## Відомі обмеження та компроміси (Known Issues & Compromises)

1. **Компенсація — «краща спроба».** Якщо розархівація теж не вдалася, помилка лише логується, і ростер лишається `ARCHIVED` без матчу. Повноцінна сага з повторами не реалізована.
2. **Архівація ростера відбувається поза транзакцією БД.** Між кроками 4 і 5 можливий збій процесу, і тоді компенсація не виконається.
3. **`matches.roster_id` не є справжнім FK**, бо ростери живуть в іншій базі (`roster-service`). Цілісність забезпечується перевіркою через `RosterGateway`.
4. **Зберігається лише один гравець на матч** (той, хто надіслав результат), хоча модель `Match` і таблиця `match_players` підтримують кількох.
5. **`isAfk` не зберігається.** Прапорець впливає лише на розрахунок рейтингу.
6. **Структура DTO в `MatchController` лишилась вкладеними `record`-ами** — це зменшує кількість файлів, але змішує транспортні типи з контролером.
7. **Повторні спроби та таймаути** (`@Retryable`) на HTTP-клієнтах не покриті автоматичними тестами, бо Mockito обходить Micronaut AOP.

---

## Пов'язані рішення (Related)

- `match-analytics-service/src/main/java/.../domain/model/Match.java` — агрегат та інваріанти.
- `match-analytics-service/src/main/java/.../application/MatchApplicationService.java` — use case і компенсація.
- `match-analytics-service/src/main/java/.../infrastructure/rest/MatchController.java` — мапінг помилок у HTTP.
- `match-analytics-service/src/main/resources/db/migration/V1__create_analytics_schema.sql` — схема БД.
