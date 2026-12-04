# ADR 004 — Консолідація `rank-calculator-service` як внутрішнього доменного модуля `match-analytics-service`

**Статус:** Proposed
**Дата:** 2026-12-04
**Область:** мікросервісна топологія, `match-analytics-service`, `rank-calculator-service`, Google Cloud Run

---

## 1. Контекст (Context)

Поточна архітектура системи **Valorant Tactical Hub (`vth-cnu-2026`)** складається зі SPA-фронтенду та трьох бекенд-мікросервісів на Java 25 і Micronaut 5:

1. **`roster-service`** (порт `8080`, БД `roster_db`) — керує тактичним драфтом, ролями (`CAPTAIN` / `PLAYER`), машиною станів ростеру (`DRAFT -> LOCKED -> ARCHIVED`) та HATEOAS-навігацією (`_links`).
2. **`match-analytics-service`** (порт `8081`, БД `analytics_db`) — оркеструє фіксацію завершеного матчу (`POST /api/v1/matches/submit`), виконує компенсуючу сагу з `roster-service` і зберігає історію ігор у PostgreSQL.
3. **`rank-calculator-service`** (порт `8082`, без БД) — *Stateless Pure Domain Service*, який надає єдиний внутрішній ендпоінт `POST /internal/v1/calculate-rating` для розрахунку зміни рейтингу (`deltaRR`) і статусу рангу (`tierStatus`) за формулою `RatingPolicy`.

Практична експлуатація системи локально та у Google Cloud Run (`min-instances=0`, Neon PostgreSQL) виявила суттєвий дисбаланс між архітектурною цінністю окремого `rank-calculator-service` та операційними й мережевими витратами на його підтримку:
- `rank-calculator-service` містить менше ніж 100 рядків бізнес-коду (`RatingPolicy` + `RankController`), не володіє жодними персистентними даними і має **рівно одного споживача** — `match-analytics-service`.
- Фронтенд ніколи не звертається до `rank-calculator-service` напряму (зокрема, `prewarmCloudServices()` у `frontend/src/main.js` не знає його URL і не може пробудити його від *scale-to-zero*).
- Синхронний ланцюжок `Frontend -> match-analytics-service -> roster-service -> rank-calculator-service -> roster-service` створює зайвий мережевий хоп і каскадні затримки холодного старту.

Потрібно прийняти обґрунтоване архітектурне рішення: залишити `rank-calculator-service` окремим мережевим сервісом чи інтегрувати його всередину `match-analytics-service` як ізольований доменний пакет.

---

## 2. Рішення (Decision)

**Пропонується об'єднати (merge) `rank-calculator-service` із `match-analytics-service`**, перенісши доменну логіку розрахунку рейтингу (`RatingPolicy` та її конфігуровані `@Singleton`-реалізації через `jakarta.inject`) у виділений доменний підпакет `ua.cdu.edu.fotius.fspm.valorant.analytics.domain.rating`, та вивести окремий контейнер `rank-calculator-service` з деплоймент-пайплайна Cloud Run.

Зовнішній REST API контракт для клієнтів (`POST /api/v1/matches/submit`, `GET /api/v1/matches/history/{playerId}` та всі маршрути `roster-service`) **залишається на 100% незмінним**.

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

## 3. Обґрунтування за чотирма архітектурними критеріями

### 3.1. DDD Bounded Contexts та темп змін (Volatility)

- **Єдність обмеженого контексту:** У предметній області змагальних матчів Valorant обчислення `deltaRR` та `tierStatus` не існує поза фактом завершеного матчу — результат розрахунку негайно записується в таблицю `match_players` (`delta_rr`, `tier_status`) у межах однієї бізнес-операції `submitMatch`. Отже, `RatingPolicy` є класичним **Domain Service / Strategy Policy** усередині *Match & Competitive Rating Bounded Context*, а не окремим контекстом із власною моделлю стану чи власним `Ubiquitous Language`.
- **Синхронна волатильність даних (Data Coupling):** Будь-яка еволюція ігрової телеметрії матчу (наприклад, врахування `firstBloods`, `spikePlants`, `clutchWins` або рангу суперників) вимагає синхронної модифікації `MatchSubmissionRequest`, HTTP-клієнта `RankCalculatorClient`, DTO `RankCalculationRequest` та SQL-схеми `match_players`. Рознесення їх по різних мікросервісах породжує антипатерн *Distributed Monolith / Shotgun Surgery*.
- **Волатильність правил балансу:** Коефіцієнти нарахування RR (базова нагорода за перемогу, поріг MVP ACS, штраф за AFK) можуть змінюватися від сезону до сезону, але ця варіативність елегантно вирішується через **Dependency Injection (`@Singleton RatingPolicy`)** та зовнішню конфігурацію (`application.yml` / змінні оточення Cloud Run) без виділення окремого мережевого процесу.

### 3.2. Модель масштабованості Scale Cube (осі X, Y, Z)

За тривимірною моделлю масштабування **Scale Cube** *(Abbott & Fisher)*:

- **Вісь Y (Функціональна декомпозиція):** Відокремлення сервісу по осі Y виправдане тоді, коли підсистема має кардинально інший профіль споживання ресурсів (наприклад, GPU/CPU-інтенсивна обробка відео або важка ML-модель) або незалежну команду розробки. `RatingPolicy.calculate()` виконує ~10 цілочисельних арифметичних операцій у пам'яті за **менш ніж 1 мікросекунду CPU** і не використовує I/O. Виділення для цього окремої JVM є антипатерном **Nano-service**.
- **Вісь X (Горизонтальне клонування):** Google Cloud Run автоматично масштабує `match-analytics-service` по осі X (`0..N` інстансів відповідно до вхідного RPS). Вбудований in-process бін `RatingPolicy` є потокобезпечним і безкоштовно клонується разом із кожним інстансом `match-analytics-service`.
- **Вісь Z (Секціонування / шардування даних):** Оскільки розрахунок рейтингу не має власного сховища (stateless), шардування трафіку за регіонами гравців (`EUW`, `NA`, `KR`) визначається виключно партиціонуванням `analytics_db`. Окремий `rank-calculator-service` не дає жодного виграшу і на осі Z.

### 3.3. Мережеві витрати, відмовостійкість та холодний старт (`min-instances=0` у Cloud Run + Neon)

- **Ліквідація прихованого Cold Start:** У хмарній конфігурації всі сервіси розгорнуті з `--min-instances=0` задля нульової вартості простою (`$0 idle cost`). Фронтенд під час завантаження сторінки викликає `prewarmCloudServices()` для `roster-service` та `match-analytics-service`, але **не може напряму прогріти приватний `rank-calculator-service`**. У результаті перший виклик `POST /api/v1/matches/submit` після 15 хвилин неактивності завжди натикається на холодний старт `rank-calculator-service` (+3–5 с на запуск контейнера, ініціалізацію JVM та Netty), що змушувало завищувати `read-timeout: 25s` і додавати `@Retryable` у `RankCalculatorClient`.
- **Зменшення латентності на гарячому шляху:** Заміна міжсервісного HTTPS-виклику (серіалізація JSON -> TCP/TLS у Cloud Run Envoy -> десеріалізація -> зворотна передача, `~5–25 мс`) на локальний виклик методу інтерфейсу `RatingPolicy` у купі JVM (`~0.001 мс`) скорочує затримку етапу розрахунку на 4 порядки.
- **Підвищення математичної доступності (Availability):** За послідовної синхронної взаємодії підсумкова доступність операції дорівнює добутку доступностей вузлів:
  $$A_{\text{submit}} = A_{\text{analytics}} \times A_{\text{roster}} \times A_{\text{rank}}$$
  Якщо кожен сервіс у хмарі має $A = 99.5\%$ (з урахуванням cold-start та мережевих збоїв), прибирання `rank-calculator-service` з мережевого ланцюжка підвищує надійність з $0.995^3 \approx 98.51\%$ до $0.995^2 \approx 99.00\%$ і усуває цілий клас помилок часткової відмови мережі.

### 3.4. Когнітивне навантаження та операційна складність

- **Зменшення операційного податку (DevOps & FinOps):** Видалення зайвого сервісу скорочує кількість бекенд-контейнерів на **33%** (з 3 до 2):
  - мінус один Docker-образ у `make build-docker` та Google Artifact Registry (`cnu-repo`);
  - мінус один крок `gcloud run deploy` у `Makefile` і мінус змінні оточення `RANK_CALCULATOR_URL` / `RANK_SERVICE_URL`;
  - економія **512 MiB** зарезервованої оперативної пам'яті Cloud Run під час пікового навантаження та ~128–384 MiB RAM при локальному запуску всіх сервісів на ноутбуках розробників з 8 ГБ ОЗП (`LOCAL_DEV_8GB_RAM.md`).
- **Зниження когнітивного навантаження команди (Team Topologies):** Розробникам не потрібно підтримувати дубльовані DTO (`RankCalculatorClient.RankCalculationRequest` vs `RankController.RankCalculationRequest`), мокувати мережевий клієнт у `MatchControllerTest`, підтримувати окремий `/api/v1/health` ендпоінт і корелювати розподілені логи між двома сервісами під час відлагодження одного матчу.

---

## 4. Наслідки (Consequences)

### Позитивні (`+` переваги)

- **`+` Суттєве прискорення `POST /api/v1/matches/submit` у хмарі:** повністю зникає непередбачуваний cold start `rank-calculator-service` (`+3–5 с`) та накладні витрати на внутрішній HTTP/TLS-виклик.
- **`+` Вища відмовостійкість саги:** зменшується кількість синхронних мережевих залежностей перед виконанням `archiveRoster` і транзакції у `analytics_db`.
- **`+` Спрощення CI/CD, деплою та локальної розробки:** швидша збірка Gradle/Jib, простіший `Makefile`, менше споживання RAM на локальних машинах (лише 2 JVM-процеси замість 3).
- **`+` Усунення дублювання контрактів:** замість трьох копій структури статистики бою використовується єдина типізована доменна модель `MatchStats` / `RatingResult` усередині `match-analytics-service`.

### Негативні (`-` свідомо прийняті компроміси)

- **`-` Відсутність незалежного деплою логіки рейтингу:** зміна алгоритму у Java-коді `RatingPolicy` потребуватиме повторного збирання й деплою всього `match-analytics-service` (проте зміна числових коефіцієнтів формули без зміни коду залишається можливою через змінні оточення Cloud Run та `@Property` / DI).
- **`-` Неможливість прямого перевикористання іншими мовами по HTTP:** якщо в майбутньому з'явиться новий сервіс іншою мовою (наприклад, Python-сервіс турнірної симуляції), він не зможе викликати `/internal/v1/calculate-rating` напряму. Свідомий компроміс за принципом **YAGNI**: за появи реального другого споживача ендпоінт розрахунку можна відкрити на самому `match-analytics-service` або повторно виділити сервіс.
- **`-` Ризик розмивання модульних меж усередині одного сервісу:** без фізичного мережевого бар'єра розробники можуть змішати код розрахунку рейтингу з SQL-запитами JDBI. Компроміс контролюється суворим розділенням пакетів за принципами **Hexagonal Architecture / Pragmatic DDD** (`domain.rating.RatingPolicy` без залежностей на `infrastructure` чи `org.jdbi`).
