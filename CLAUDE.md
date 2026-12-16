# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

BioRxiv service: fetches newly published preprints from the bioRxiv API on a daily schedule (with pagination), stores them in PostgreSQL, matches them to users' category subscriptions, and delivers notifications through a Telegram bot, subject to a per-user daily article limit. See `README.md` for the product overview.

Stack: Java 21, Spring Boot 4.1 (Web MVC, RestClient, Data JPA/Hibernate, Flyway, Bean Validation, Actuator, DevTools), PostgreSQL, Lombok, MapStruct, TelegramBots 10 (long-polling Spring Boot starter + OkHttp client), Maven, Docker Compose. Bots: prod `@biorxiv_daily_bot`, dev `@biorxiv_daily_dev_bot`; their BotFather profile texts and pictures are in `docs/telegram-bots.md` (must say unofficial, not affiliated with bioRxiv/CSHL).

Work is tracked as GitHub issues on the org project "task tracker". Branches are named `<issue-number>-<task-slug>` (e.g. `11-run-tests-on-every-pull-request-ci`); PR bodies say `Closes #<issue>`. (Branches before #11 used a separate counter.)

## Commands

Use the Maven wrapper (`./mvnw` in Bash, `.\mvnw.cmd` in PowerShell). Tests need Docker running (Testcontainers).

```bash
./mvnw clean package                                     # build + tests
./mvnw test -Dtest=PersistenceMappingTests               # single class
./mvnw test -Dtest=PersistenceMappingTests#telegramIdIsUnique   # single method
./mvnw spring-boot:run                                   # run against DB from .env
./mvnw spring-boot:run -Dspring-boot.run.arguments=--spring.main.web-application-type=none  # start, migrate, validate (stays up: scheduler)
./mvnw spring-boot:run -Dspring-boot.run.arguments=--biorxiv.fetch.run-on-startup=true       # fetch from the live bioRxiv API at startup
./mvnw spring-boot:test-run                              # run with a throwaway Testcontainers Postgres
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev     # with the dev Telegram bot (long polling; token from .env)
docker compose up -d                                     # local Postgres (container biorxiv-postgres)
docker build -t biorxiv-service:local .                  # prod image (multi-stage, builds the jar inside Docker)
```

On this Windows machine `docker` is not on the shell PATH; prefix `PATH="/c/Program Files/Docker/Docker/resources/bin:$PATH"` in Bash. Inspect the local DB with `docker exec biorxiv-postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "..."'`.

No linter/formatter is configured.

CI: `.github/workflows/ci.yml` (GitHub Actions, job "Build and test") runs `./mvnw verify` on every pull request, and on pushes to `main` through `docker-publish.yml`, which calls it (`workflow_call`); Testcontainers uses the runner's Docker. `mvnw` must keep its executable bit in git (`git update-index --chmod=+x mvnw`) — Windows checkouts don't preserve it. `*.sh` are checked out with LF (`.gitattributes`) because they run on the server.

## Deploy

Full runbook: `deploy/DEPLOY.md`. The repo is public: keep the server address and other secrets out of it (they live in GitHub secrets and the server's `.env`).

- `.github/workflows/docker-publish.yml`, on every push to `main`: `ci.yml` tests → build the `Dockerfile` → push `ghcr.io/biorxiv-feed/biorxiv-service:latest` and `:sha-<short>` (GHCR names must be lower case, hence the explicit `IMAGE`) → `deploy` job (environment `production`, secrets `DEPLOY_TARGET`, `DEPLOY_SSH_KEY`, `DEPLOY_KNOWN_HOSTS`) SSHes in with a key whose `authorized_keys` entry is `command=".../deploy.sh",restrict`, so it can only run `deploy/deploy.sh` (pull `app`, `up -d`, prune). Runs queue, never cancel.
- Server: `~/biorxiv-service` holds `docker-compose.prod.yaml`, `.env` (from `.env.prod.example`), `deploy.sh`, `backup.sh` (daily cron `pg_dump`, 14 days). They are copied by hand (`scp`); the server doesn't update them. It is the same 1 GB server as reminder-bot (a separate compose stack), so memory is tight: `app` `mem_limit` 448m (Dockerfile: `MaxRAMPercentage=50`, Serial GC, `-Xss512k`), `db` 160m with small `shared_buffers`, plus swap. `application-prod.yaml` keeps the Hikari pool at 5 and Tomcat at 10 threads.
- `db` is `postgres:18` (keep in sync with `docker-compose.yml` and `TestcontainersConfiguration`), volume mounted at `/var/lib/postgresql` (the 18+ layout), published on the server's **loopback only** (`127.0.0.1:5433`, for an SSH tunnel from the PC with the read-only role `biorxiv_ro`; never without `127.0.0.1`, since Docker bypasses ufw). The app has no published port either; `/actuator/health` (the only exposed endpoint, details hidden, includes the DB) serves the container healthcheck via `curl` (present in the temurin JRE image).
- Rollback / pause auto-deploy: `APP_TAG=sha-<short>` in the server's `.env`. Flyway migrations are not undone by a rollback, so keep them backward compatible.
- The image runs the `prod` profile (`SPRING_PROFILES_ACTIVE=prod`) as a non-root user; the optional `./.env` import finds nothing in the container, and all values come from compose env vars. Don't poll the prod bot from anywhere else (409).

## Architecture

Monolith covering four business areas — article (bioRxiv retrieval/persistence), user (Telegram users, `daily_article_limit`), subscription (user ↔ category), notification (per-(user, article) delivery tracking).

Code is organized **by layer**, not by business area (chosen by the user):

- `com.biorxiv.entity` — all JPA entities and enums (`Article`, `User`, `Subscription`, `Notification`, `NotificationStatus`)
- `com.biorxiv.repository` — all Spring Data repositories (`<Entity>Repository`)
- `com.biorxiv.service` — service interfaces (`<Entity>Service`, one per entity); `com.biorxiv.service.impl` — their `@Service` implementations (`<Entity>ServiceImpl`)
- `com.biorxiv.client` — `BiorxivClient` interface (`client.impl` HTTP implementation, `client.dto` JSON records); `com.biorxiv.mapper` — MapStruct mappers; `com.biorxiv.scheduler` — `@Scheduled` jobs; `com.biorxiv.bot` — the Telegram bot (see "Telegram bot" below), `bot.command` — one `CommandHandler` per command
- `com.biorxiv.config` (`ClockConfig`, `BiorxivClientConfig`, `BiorxivProperties`, `SchedulingConfig`, `TelegramBotConfig`, `TelegramBotProperties`, `TelegramDeliveryProperties`), `com.biorxiv.exception` (`NotFoundException`), `com.biorxiv.util` (`CategoryUtils`, `BiorxivCategory`)
- Future layers follow the same pattern, not per-module packages.

Repositories hold only query methods that a known feature needs (dedup checks, subscriber lookup by category, delivery queue, daily-limit count) — business rules belong in services.

### Service conventions

- Callers depend on the interface; implementations use `@Slf4j`, `@RequiredArgsConstructor` (constructor injection) and class-level `@Transactional`, with `@Transactional(readOnly = true)` on read methods. Updates rely on dirty checking (modify the managed entity, no explicit `save`).
- Services may call other services (e.g. `SubscriptionService` → `UserService.getById`) rather than reaching into another entity's repository.
- Missing entity → `NotFoundException`; invalid argument → `IllegalArgumentException`.
- Logging (`@Slf4j`; level set by `logging.level.com.biorxiv`, default `info`):
  - `info`: state changes and run summaries. Per item only where each item matters: every **new** article in a fetch, every sent notification, (un)subscribe, user changes.
  - `debug`: per-page/per-batch detail, already-stored articles, no-op calls (already subscribed, already inactive), window choice.
  - `trace`: `ArticleServiceImpl` per-item saves/duplicates (the fetch already logs them).
  - `warn`: something was dropped or degraded but the app carries on: skipped records, new articles with a category outside the catalogue, catch-up limit hit, failed HTTP attempts (`RetryEventLogger`), failed deliveries, users deactivated after a 403, unknown buttons, ignored updates, unexpected API status.
  - `error`: a whole run failed (scheduler), with the stack trace.
  - Log ids, not usernames or message content. Article titles are public data and are logged, cut to 100 characters. Exception: the bot logs incoming message text at `debug` (cut to 100 characters, one line), which only the dev profile switches on.
- "Now" comes from the injected `Clock` bean, never `LocalDateTime.now()` — tests replace it with a fixed clock. (`created_at` is the exception: Hibernate's `@CreationTimestamp` uses system time.)
- Categories are matched as exact strings, so every write and lookup goes through `CategoryUtils.normalize` (trim, collapse spaces, lower case). Article and subscription categories must use the same form.
- `BiorxivCategory` is the fixed catalogue of bioRxiv's 27 subject areas (`value()` normalized, `label()` for display). `SubscriptionService.subscribe` accepts only `BiorxivCategory.subscribable()` — the 25 still posted to; epidemiology and clinical trials moved to medRxiv in 2019 and appear only on old articles. The fetch stores articles with an unknown category but logs a `warn` for each new one; add the category to the enum if bioRxiv introduces one. `/categories` builds its buttons from `subscribable()`.
- Business rules currently in services: daily limit `User.DEFAULT_DAILY_ARTICLE_LIMIT` (5, also the DB default — change both together), which users can view (`/limit`) but not change — `NotificationService.remainingDailyQuota` reads the per-user column, so an individual override is a DB update; a failed notification is retried while `PENDING` and becomes `FAILED` after `NotificationService.MAX_ATTEMPTS` (3); the limit applies twice — `createForArticle` creates nothing for a user whose sent-today plus `PENDING` count has reached it (the article is still stored), and delivery marks anything still over it (or for inactive users) `SKIPPED` — kept, never sent, reason in `last_error`; status updates on a non-`PENDING` notification are ignored with a warning. Entities reference each other via JPA relationships (`Subscription`/`Notification` → `User`, `Notification` → `Article`). JPQL that names an enum constant uses its FQN (`com.biorxiv.entity.NotificationStatus.SENT`) — update it if the package moves.

### Telegram bot

- Flow: `BiorxivTelegramBot.consume` → `BotCommandDispatcher` (`onMessage` / `onButton`) → a `CommandHandler` → reply sent by `TelegramSender`. Handlers return the reply (`SendMessage`) instead of sending it.
- Commands: `/start` (register or reactivate), `/categories` (inline buttons, data `cat:<BiorxivCategory constant>`, a tap toggles the subscription and redraws the keyboard), `/my`, `/limit` (articles left today out of the fixed daily limit; arguments ignored), `/stop` (deactivate; subscriptions kept), and `/help`, which the dispatcher answers itself from the handler list. The same list is registered as the Telegram menu (`setMyCommands`) after the bot starts. To add a command, add a `@Component @Order(n)` `CommandHandler` in `bot.command`; the menu and `/help` pick it up.
- Only private chats are handled (a user's chat id = their Telegram id; group messages are ignored). The sender is registered on first contact with any command. Plain text and unknown commands get a hint to use `/help`.
- `TelegramSender` sends every call (replies and deliveries), never throws, and returns a `SendResult` (`Sent`, `Blocked` 403, `Rejected` other 4xx, `RateLimited` 429, `Unavailable` 5xx/network). On 403 it deactivates the user.

### Notification delivery

- Flow: `NotificationDeliveryScheduler` (`telegram.delivery.interval`, fixed delay; only while the bot is on) → `NotificationDeliverer.deliverPending()` → `NotificationService.findPendingBatch(afterId, size)` (keyset by id, so rows left `PENDING` for a retry aren't re-read in the same run) → `NotificationMessages.of` (HTML: title, ≤3 authors + "et al.", category label, posting date, `https://doi.org/<doi>`) → `SendThrottle` → `TelegramSender.send`.
- Per user: `remainingDailyQuota` is read once per run and counted down; beyond it → `markSkipped`. Inactive users (or blocked during the run) → skipped. `Sent` → `markSent`; `Blocked`/`Rejected` → `markFailed` (attempt counted); `RateLimited`/`Unavailable` → the run stops, nothing marked (Telegram's problem, not the message's).
- Not `@Transactional`, like the fetch: each status update commits on its own; no transaction is open while throttling or calling Telegram. Known gap: if Telegram accepted a message but `markSent` fails, it is sent again next run.
- `SendThrottle` (global gap from `messages-per-second`, per-chat gap `per-chat-interval`) sleeps on the scheduler thread; `spring.task.scheduling.pool.size: 2` keeps the fetch from waiting behind it. Tests pass a fake clock/sleeper through `NotificationDeliverer`'s package-private constructor.
- Logging: one `info` line per command and button tap (user id, duration); `error` with the stack trace if a handler fails (the user gets an apology). Ids only: the text of unknown commands and incoming messages is logged at `debug`.

### bioRxiv retrieval

- Flow: `ArticleFetchScheduler` → `ArticleFetchService.fetchLatest()` → `BiorxivClient.fetchPage` (per page) → `BiorxivArticleMapper` → `ArticleService.saveAllNew` (dedup on doi+version, normalizes category/type) → `NotificationService.createForNewPapers` (same page).
- Notifications are created per page, right after the page is saved, not after the run: a failure on a later page must not leave already-saved articles without notifications (the next run sees them as stored). Only new papers notify: version 1 and type not `withdrawn`; revisions and withdrawal notices are stored but notify nobody. Each (user, article) gets at most one notification (unique constraint + existence check).
- API facts (verified against live responses): 30 records per page; paginate by `cursor += page size` until `cursor >= total` or the page is empty. `total`, `cursor`, `count_new_papers` and every record field arrive as **strings** (Jackson coerces the numbers). An empty window returns `{"messages":[{"status":"no posts found"}],"collection":[]}`. `published` is `"NA"` until there's a journal DOI. `type` and `category` casing varies over the years ("New Results" / "new results", "Cell Biology " with a trailing space), hence normalization. Revisions (version > 1) are separate records and are stored.
- `ArticleFetchServiceImpl` is deliberately **not** `@Transactional`: no DB transaction stays open across HTTP calls, and each page commits on its own. Records that won't map, or that lack a NOT NULL field, are skipped with a `warn`.
- Fetch window: `today − lookback-days` .. today, extended back to `max(publication_date) − 1` after downtime, but never earlier than `today − max-catch-up-days`. There is no separate sync-state table.
- `@Retryable` (Spring Framework 7, enabled by `@EnableResilientMethods` in `SchedulingConfig`) is on `BiorxivClientImpl.fetchPage`. It retries only network errors (`ResourceAccessException`), 5xx and 429; other 4xx and parse errors fail immediately. Settings are `biorxiv.api.retry.*` (placeholders in the annotation).
- **Pitfall:** Spring looks for `@Retryable` on the *invoked* method. With a JDK interface proxy that's `BiorxivClient.fetchPage`, so an annotation on the impl is silently ignored. The app uses CGLIB class proxies (Boot default `spring.aop.proxy-target-class=true`), where it works. Slice tests that need retry must `@ImportAutoConfiguration(AopAutoConfiguration.class)` (see `BiorxivClientRetryTests`).
- HTTP timeouts are Boot's `spring.http.clients.*`. Don't set a custom request factory on the `RestClient`, because it would bypass `MockRestServiceServer` in `@RestClientTest`.
- MapStruct: the processor runs after Lombok (`lombok-mapstruct-binding` in `annotationProcessorPaths`). In `BiorxivArticleMapper`, `trimToNull` applies to every String→String mapping.

### Persistence conventions

- **Flyway owns the schema** (`src/main/resources/db/migration`, `V<n>__<desc>.sql`); `spring.jpa.hibernate.ddl-auto=validate` makes startup fail if entities drift from migrations. Any entity change needs a new migration — never edit an applied one.
- Entities: Lombok `@Getter @Setter @Builder`, protected no-arg constructor, `@ToString(onlyExplicitlyIncluded = true)` with relationships excluded. No `@Data`, no custom `equals/hashCode` (identity semantics). Defaults that mirror DB defaults use `@Builder.Default`.
- IDs: `BIGINT GENERATED BY DEFAULT AS IDENTITY` + `GenerationType.IDENTITY`.
- Timestamps are `TIMESTAMP` (no time zone) ↔ `LocalDateTime`, **always UTC**: `Clock.systemUTC()`; `main` sets the JVM default zone to UTC (needed by `@CreationTimestamp`); surefire runs tests with `-Duser.timezone=UTC`. Dates ↔ `LocalDate`. `publication_date` is bioRxiv's calendar date, stored as given. A future per-user time zone should convert the user's local day into a UTC range for queries such as `countSentToUserBetween`.
- `TEXT` columns need `columnDefinition = "TEXT"` or schema validation fails.
- `@ManyToOne` is always `LAZY`; `@OneToMany` sides are `mappedBy`, read-only (no setter), and have **no cascade** — deleting a user/article must not silently remove history.
- Enums persist with `EnumType.STRING`; renaming a constant requires a data migration.
- Constraint/index names are declared both in SQL and in `@Table` (`uk_*`, `fk_*`, `idx_*`, `ck_*`). Single-column indexes on `user_id` are intentionally omitted where a composite unique constraint already leads with it.

## Configuration

- **Never read `.env`** (no Read/cat/Get-Content/grep on it, not even masked). Use `.env.example` for variable names; if an actual value is needed, ask the user.
- `application.yaml` imports `./.env` (`spring.config.import: optional:file:./.env[.properties]`) for `DB_HOST/DB_PORT/DB_NAME/DB_USERNAME/DB_PASSWORD`; the same `.env` drives `docker-compose.yml`. Run from repo root. Template: `.env.example`.
- Profiles: none is active by default, and then the Telegram bot is off (`telegram.bot.enabled=false`; the starter's `telegrambots.enabled` follows it, so nothing polls Telegram). `dev` (`application-dev.yaml`) runs the dev bot from `TELEGRAM_BOT_DEV_TOKEN`/`TELEGRAM_BOT_DEV_USERNAME`, `prod` the real bot from `TELEGRAM_BOT_PROD_*`. Only one process may long-poll a bot at a time (Telegram answers 409 Conflict otherwise).
- Tests ignore `.env`: `TestcontainersConfiguration` supplies a `@ServiceConnection` Postgres (`postgres:18`, same as compose — keep them in sync). DB tests must `@Import(TestcontainersConfiguration.class)` (it is `public`, so tests can live in the package they test, e.g. `com.biorxiv.repository.UserRepositoryTests`). Service tests are `@DataJpaTest` + `@Import({TestcontainersConfiguration.class, ServiceTestConfiguration.class})`. That adds the service impls, the MapStruct mapper, `BiorxivProperties`, a `FakeBiorxivClient` (call `reset()` in `@BeforeEach`) and a fixed UTC `Clock` at `ServiceTestConfiguration.NOW` — keep that import list identical across test classes so they share one Spring context (one container); `@DataJpaTest` + `TestEntityManager` (Boot 4 packages: `org.springframework.boot.data.jpa.test.autoconfigure`, `org.springframework.boot.jpa.test.autoconfigure`) runs Flyway against the container. Build valid articles with `TestArticles.article(doi, version)` (fills the NOT NULL columns). `BiorxivServiceApplicationTests` sets `biorxiv.fetch.enabled=false` and `telegram.bot.enabled=false` so tests never call bioRxiv or Telegram; The bot tests (`com.biorxiv.bot`, `bot.command`) are plain unit tests with a mocked `TelegramClient` and mocked services; `BotUpdates` builds the incoming updates. `BiorxivClientTests` is a `@RestClientTest` (`org.springframework.boot.restclient.test.autoconfigure`) against JSON fixtures in `src/test/resources/biorxiv/` copied from real responses.
