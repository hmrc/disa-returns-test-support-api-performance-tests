# disa-returns-test-support-api-performance-tests

Performance test suite for the DISA Returns Test Support API, using [performance-test-runner](https://github.com/hmrc/performance-test-runner) under the hood.

## Pre-requisites

### Services

Start Mongo Docker container following instructions from the [MDTP Handbook](https://docs.tax.service.gov.uk/mdtp-handbook/documentation/developer-set-up/set-up-mongodb.html).

Start the standard DISA Returns profile:

```bash
sm2 --start DISA_RETURNS_ALL
```

The profile includes `AUTH_LOGIN_API` and `DISA_REPORTING_STUBS`. Use builds that support the six-digit test references.
Until those builds are available, run the affected checkouts from source.

When running from source, pass these settings to `sbt` before `run`:

- `-Dapplication.router=testOnlyDoNotUseInAppConf.Routes` on `disa-returns`, `disa-returns-stubs`, and
  `disa-reporting-stubs` for cleanup.

Leave enrolment verification and agent authentication enabled. Each injected user gets a unique reference from
`Z400000`–`Z799999`. Setup creates one agent bearer token per batch of up to 250 references, with a delegated
enrolment for each member of the batch.

Cleanup runs before and after the simulation using bulk `POST` requests in batches of 1,000:

- `/test-only/monthly` on `DISA_RETURNS`
- `/test-only/reconciliation-report-data/cleanup` on `DISA_REPORTING_STUBS`
- `/test-only/reporting-window-overrides/cleanup` on `DISA_RETURNS_STUBS`

Cleanup is scoped to allocated references and reports all failures together. Do not overlap suite executions.

### Logging

The default log level for all HTTP requests is set to `WARN`. Configure [logback.xml](src/test/resources/logback.xml) to update this if required.

### WARNING :warning:

Do **NOT** run a full performance test against staging from your local machine. Please [implement a new performance test job](https://docs.tax.service.gov.uk/mdtp-handbook/documentation/mdtp-test-approach/performance-testing/performance-test-a-microservice/index.html) and execute your job from the dashboard in [Performance Jenkins](https://performance.tools.staging.tax.service.gov.uk).

## Tests

### Routes Under Test

- `POST /monthly/:zReference/reconciliation`
- `PUT /monthly/:zReference/reporting-window-override`

Reporting-window override payloads are generated around the current instant. Smoke runs also verify:

- `GET /monthly/:zReference/:taxYear/:month/results` on `DISA_REPORTING_STUBS` returns the six generated issues.
- `GET /disa-returns-submission/reporting-window/status/:zReference` on `DISA_RETURNS_STUBS` returns `reportingWindowOpen: true`.
- An override for an unassigned Z-reference returns `403`.

Full load runs skip these verification reads.

### Bash Scripts

- `./smoke-run-tests.sh` runs every journey locally with one user per journey.
- `./local-run-tests.sh` runs the full local performance test using the configured journey loads.

Both scripts stop immediately if Gatling fails.

Run either script from the repository root, for example:

```bash
./smoke-run-tests.sh
```

### Commands

Run formatting and compile the test suite before committing:

```bash
sbt precommit
```

Run smoke test (locally) as follows:

```bash
sbt -Dperftest.runSmokeTest=true -DrunLocal=true "Gatling / test"
```

Run full performance test (locally) as follows:

```bash
sbt -DrunLocal=true "Gatling / test"
```

Run smoke test (staging) as follows:

```bash
sbt -Dperftest.runSmokeTest=true -DrunLocal=false "Gatling / test"
```

## Scalafmt

Check all project files are formatted as expected as follows:

```bash
sbt scalafmtCheckAll scalafmtSbtCheck
```

Format `*.sbt` and `project/*.scala` files as follows:

```bash
sbt scalafmtSbt
```

Format all project files as follows:

```bash
sbt scalafmtAll
```

## License

This code is open source software licensed under the [Apache 2.0 License]("http://www.apache.org/licenses/LICENSE-2.0.html").
