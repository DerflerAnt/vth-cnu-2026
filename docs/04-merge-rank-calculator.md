# ADR 004 — Консолідація `rank-calculator-service` як внутрішнього доменного модуля `match-analytics-service`

**Статус:** Proposed
**Дата:** 2026-12-04
**Область:** мікросервісна топологія, `match-analytics-service`, `rank-calculator-service`, Google Cloud Run

---

## 1. Контекст (Context)

Система **Valorant Tactical Hub (`vth-cnu-2026`)** складається зі SPA-фронтенду та трьох мікросервісів на Java 25 і Micronaut 5:

1. **`roster-service`** (`8080`, БД `roster_db`) — керує драфтом, ролями (`CAPTAIN` / `PLAYER`), станами ростеру (`DRAFT -> LOCKED -> ARCHIVED`) та HATEOAS `_links`.
2. **`match-analytics-service`** (`8081`, БД `analytics_db`) — оркеструє фіксацію матчу (`POST /api/v1/matches/submit`), виконує сагу з `roster-service` і зберігає історію матчів.
3. **`rank-calculator-service`** (`8082`, без БД) — *Stateless Pure Domain Service* з єдиним внутрішнім маршрутом `POST /internal/v1/calculate-rating` (`RatingPolicy` -> `deltaRR`, `tierStatus`).

Експлуатація у Google Cloud Run (`min-instances=0`, Neon PostgreSQL) виявила непропорційні витрати на утримання `rank-calculator-service` окремим мережевим сервісом:
- сервіс налічує < 100 рядків коду, не має власної БД і обслуговує **рівно одного споживача** (`match-analytics-service`);
- `prewarmCloudServices()` у `frontend/src/main.js` не знає внутрішнього URL `rank-calculator-service`, тому при першому `POST /api/v1/matches/submit` після простою він завжди стартує «на холодну»;
- синхронний ланцюжок `Frontend -> match-analytics-service -> roster-service -> rank-calculator-service -> roster-service` додає зайву точку мережевої відмови.

---

## 2. Рішення (Decision)

**Об'єднати `rank-calculator-service` із `match-analytics-service`**, перенісши інтерфейс `RatingPolicy` та його конфігуровану `@Singleton`-реалізацію (`jakarta.inject`) у доменний пакет `ua.cdu.edu.fotius.fspm.valorant.analytics.domain.rating`, і вилучити окремий контейнер `rank-calculator-service` із Cloud Run.

Публічний REST-контракт для фронтенду (`POST /api/v1/matches/submit`, `GET /api/v1/matches/history/{playerId}` та всі ендпоінти `roster-service`) не змінюється.

```mermaid
flowchart LR
    subgraph Before["Поточна топологія (3 сервіси)"]
        FE1["Frontend SPA"] -->|"POST /matches/submit"| MA1["match-analytics-service"]
        MA1 -->|"GET / archive / unarchive"| RS1["roster-service"]
        MA1 -->|"HTTP POST /internal/v1/calculate-rating"| RC1["rank-calculator-service (Stateless JVM)"]
        MA1 --> DB1[("analytics_db")]
        RS1 --> DB2[("roster_db")]
    end

    subgraph After["Цільова топологія (2 сервіси)"]
        FE2["Frontend SPA"] -->|"POST /matches/submit"| MA2["match-analytics-service + domain.rating (RatingPolicy DI)"]
        MA2 -->|"GET / archive / unarchive"| RS2["roster-service"]
        MA2 --> DB3[("analytics_db")]
        RS2 --> DB4[("roster_db")]
    end
```

---

## 3. Аналіз за чотирма критеріями

### 3.1. DDD Bounded Contexts та темп змін (Volatility)
- **Межі контексту:** Розрахунок `deltaRR` і `tierStatus` не має власного агрегата чи життєвого циклу — результат одразу зберігається в `match_players` (`delta_rr`, `tier_status`) під час фіксації матчу. `RatingPolicy` є **Domain Service / Policy** усередині контексту *Match & Competitive Rating*, а не окремим *Bounded Context*.
- **Спільна волатильність даних:** Розширення статистики бою (наприклад, додавання `firstBloods` чи `spikePlants`) вимагає одночасних змін у `MatchSubmissionRequest`, `RankCalculatorClient`, `RankCalculationRequest` і таблиці `match_players` (*Shotgun Surgery*).
- **Конфігурованість формули:** Зміна сезонних коефіцієнтів RR вирішується через `@Property` / `application.yml` та змінні оточення Cloud Run без потреби в окремому мікросервісі.

### 3.2. Модель масштабованості Scale Cube (осі X, Y, Z)
- **Вісь Y (Функціональна декомпозиція):** `RatingPolicy.calculate()` виконує ~10 цілочисельних операцій у пам'яті (< 1 мкс CPU, нуль I/O). Виділення під це окремої JVM на 512 MiB є антипатерном **Nano-service**.
- **Вісь X (Горизонтальне клонування):** Cloud Run масштабує `match-analytics-service` за конкурентністю запитів (`0..3` інстансів). Потокобезпечний `@Singleton RatingPolicy` автоматично масштабується разом із ним без додаткових витрат.
- **Вісь Z (Шардування даних):** Через відсутність стану у `rank-calculator-service` регіональне секціонування визначається виключно базою `analytics_db`; окремий сервіс не дає переваг по осі Z.

### 3.3. Мережеві витрати, відмовостійкість та холодний старт (`min-instances=0` у Cloud Run + Neon)
- **Усунення прихованого Cold Start:** При `--min-instances=0` (`\$0` у режимі простою) непрогрітий `rank-calculator-service` додає **+3–5 с** на старт контейнера та JVM під час першого `submitMatch`, через що знадобилися `@Retryable(attempts = "3")` і `read-timeout: 25s`.
- **Латентність:** Заміна HTTP/TLS-виклику з JSON-серіалізацією (`~5–25 мс`) на виклик методу в пам'яті JVM (`~0.001 мс`) прибирає зайвий мережевий хоп на критичному шляху.
- **Доступність ланцюжка:** Для синхронних викликів $A_{\text{submit}} = A_{\text{analytics}} \times A_{\text{roster}} \times A_{\text{rank}}$. За $A = 99.5\%$ на сервіс вилучення зайвої ланки підвищує розрахункову доступність із $0.995^3 \approx 98.51\%$ до $0.995^2 \approx 99.00\%$.

### 3.4. Когнітивне навантаження та операційна складність
- **DevOps та ресурси:** Скорочення бекенд-контейнерів із 3 до 2 (-33%): мінус один образ у Artifact Registry (`cnu-repo`), мінус крок деплою та змінні `RANK_CALCULATOR_URL` у `Makefile`, мінус **512 MiB** ліміту Cloud Run і ~128–384 MiB RAM під час локальної розробки.
- **Когнітивне навантаження:** Зникає дублювання DTO (`RankCalculatorClient` vs `RankController`), потреба мокувати HTTP-клієнт у `MatchControllerTest` і розбір логів у різних потоках Cloud Run для однієї операції.

---

## 4. Наслідки (Consequences)

### Позитивні (`+` переваги)
- **`+` Відсутність cold start калькулятора (`-3..5 с`):** `submitMatch` залежить лише від вже прогрітих фронтендом `match-analytics-service` та `roster-service`.
- **`+` Вища надійність саги:** менше мережевих відмов перед виконанням `archiveRoster` та SQL-транзакції в `analytics_db`.
- **`+` Простіша збірка, деплой і тестування:** менше інфраструктурного коду, швидший CI та пряме модульне тестування `RatingPolicy` без моків HTTP-клієнта.

### Негативні (`-` свідомо прийняті компроміси)
- **`-` Спільний цикл релізу коду:** зміна самого алгоритму в класі `RatingPolicy` вимагає передеплою `match-analytics-service` (зміна числових ваг залишається доступною через env-конфігурацію).
- **`-` Відсутність окремого внутрішнього HTTP API для інших мов:** за принципом **YAGNI**, поки в системі немає другого споживача розрахунку RR іншою мовою, мережевий інтерфейс не підтримується; за потреби його можна експонувати з `match-analytics-service`.
- **`-` Потреба дисципліни пакетної ізоляції:** щоб уникнути змішування розрахунку RR із SQL-запитами JDBI, пакет `domain.rating` не повинен імпортувати класи з `infrastructure`.
