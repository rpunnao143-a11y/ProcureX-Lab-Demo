# ProcureX

## Production profile

Activate the Spring `prod` profile by setting `SPRING_PROFILES_ACTIVE=prod` in the deployment environment. The production profile requires these environment variables:

- `DB_URL` — production MySQL JDBC URL
- `DB_USERNAME` — production database username
- `DB_PASSWORD` — production database password

The application does not provide defaults for these values. If a required database variable is missing, Spring fails during configuration/startup instead of falling back to the development database. The production profile validates the existing schema (`spring.jpa.hibernate.ddl-auto=validate`) and disables SQL statement logging.

The production profile does not create a database account or apply schema changes. Provision a least-privilege runtime account and prepare the expected schema through the approved database operations process before deployment.

The existing application also reads `JWT_SECRET`, `MAIL_USERNAME`, and `MAIL_PASSWORD` from the environment. Provide them through the deployment's secret-management mechanism; do not put secret values in this repository. The existing Windows DPAPI launcher and development profile are unchanged.

For a local profile smoke check, set `SPRING_PROFILES_ACTIVE=prod` in the process environment before starting the application. Do not point it at the valuable development database for tests. Production deployment should provide the same environment variable to the application service/container and use its normal secure launch mechanism.

## Frontend API and CORS configuration

During local frontend development, the frontend defaults to `http://localhost:8080/api`. Set `VITE_API_BASE_URL` at frontend build time to use a different API root. A production build requires `VITE_API_BASE_URL`; it will fail rather than silently target the local development backend. The value must be an absolute HTTP(S) URL for the API root, including `/api` when that is the server's API prefix. Vite embeds `VITE_` values into browser assets, so never put passwords, tokens, or other secrets in them.

The development backend allows the existing frontend origins on ports 5173, 5174, and 5175. With the `prod` Spring profile, set `CORS_ALLOWED_ORIGINS` to a comma-separated list of exact frontend origins (scheme, host, and optional port only; no paths or wildcard). The production application fails during startup if this variable is missing, empty, malformed, or contains a wildcard. CORS remains configured without credential support, consistent with bearer tokens sent in the `Authorization` header.

## Isolated MySQL integration tests

**Never use `procurex_db` for integration tests.** Integration tests must use the separately provisioned MySQL database named `procurex_concurrency_test` and the `test` Spring profile.

Set these environment variables in the test process using your local secret-management method:

- `TEST_DB_URL` — JDBC URL whose database path is exactly `/procurex_concurrency_test`
- `TEST_DB_USERNAME` — account dedicated to this test database
- `TEST_DB_PASSWORD` — password for that dedicated account

Before running integration tests, provision the test database and its restricted account manually through the approved MySQL administration process. The application and test setup do not create or drop the database. The test profile uses Hibernate `create-drop`, which may create and drop tables only inside the guarded test database; use an empty, disposable test database with no valuable data. SQL script initialization is disabled.

All Spring Boot integration test classes must use `@IsolatedMySqlIntegrationTest`. Its initializer runs before the Spring context is refreshed and refuses to proceed unless the `test` profile is active, the test database variables are present, and the effective datasource URL exactly matches `TEST_DB_URL` and names `procurex_concurrency_test`. It rejects `procurex_db`, other database names, and JDBC URLs containing inline username/password parameters. Unit tests that use mocks do not need this annotation.

The backend includes real-MySQL concurrency integration tests for simultaneous tender awards, competing bid acceptance, award-versus-decision, and bid-submission-versus-closure. Run them only after the dedicated database and restricted account have been provisioned and the environment variables configured. Existing database-backed tests clean up their test fixtures; the isolation guard is required before those cleanup methods can run.

The normal integration-test guard requires the exact `procurex_concurrency_test` database on a loopback MySQL host at port 3306. It also verifies the effective datasource credentials match the `TEST_DB_*` variables and rejects alternate datasource routing settings. The test profile uses Hibernate `create-drop`; it may create and drop tables in this disposable database only.

## Accepted-bid uniqueness constraint tests

The DB-2 generated-column migration and integration tests are confined to `src/test`. The migration is not run automatically. The separately provisioned `procurex_constraint_test` schema must already contain the generated column and unique index before running `AcceptedBidUniquenessIntegrationTest`; that profile uses Hibernate `validate` and the `CONSTRAINT_TEST_DB_URL`, `CONSTRAINT_TEST_DB_USERNAME`, and `CONSTRAINT_TEST_DB_PASSWORD` variables. Its initializer permits only the exact database on `localhost:3306` and checks the effective datasource settings.

Run the DB-2 integration test with:

```powershell
.\mvnw.cmd -Dtest=AcceptedBidUniquenessIntegrationTest test
```

Optional rollback instructions are documented in [`src/test/resources/db/constraint-test/README.md`](src/test/resources/db/constraint-test/README.md). They apply only to the disposable `procurex_constraint_test` database and must never be run against `procurex_db`.

## Build and deployment checklist

- Backend build: `./mvnw -DskipTests package` (PowerShell: `.\mvnw.cmd -DskipTests package`).
- Backend tests: configure the isolated test variables above before running integration tests; do not use `procurex_db`.
- Frontend checks: run `npm ci`, `npm run lint`, and `npm run build` from `Frontend`. The production build requires `VITE_API_BASE_URL` and embeds it in the browser bundle; it must contain no credentials or tokens.
- Production backend: set `SPRING_PROFILES_ACTIVE=prod`, `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `MAIL_USERNAME`, `MAIL_PASSWORD`, and `CORS_ALLOWED_ORIGINS` through the deployment secret/configuration manager. Keep the JWT key stable across restarts and provide exact frontend origins.
- Prepare the production MySQL schema through an approved, backed-up migration process before starting the application. The production profile validates the schema and does not create or update it. The DB-2 SQL in `src/test` is not a production migration.
- Terminate TLS at the application or an approved reverse proxy and configure the production API and frontend with HTTPS origins. No hosting provider or production domain is assumed here.
- The repository has no Docker/deployment manifest or Spring Boot Actuator health endpoint. Select deployment-specific process supervision, health checks, backups, and log retention before go-live.

The Windows `start-procurex.ps1` launcher is for local development and DPAPI-protected JWT key loading; it does not activate the production profile or deploy the application.
