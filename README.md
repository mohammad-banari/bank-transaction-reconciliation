# Ledger Check · Bank transaction reconciliation

[![Build and integration tests](https://github.com/mohammad-banari/bank-transaction-reconciliation/actions/workflows/verify.yml/badge.svg)](https://github.com/mohammad-banari/bank-transaction-reconciliation/actions/workflows/verify.yml)

[Run the demo](#run-the-demo) · [Run with Docker and MySQL](#persistent-mysql-with-docker) · [Tests](#tests-and-scope)

A Java 21 / Spring Boot application that compares an internal EUR ledger with a settlement file. Find payments missing from one source, inspect field-level differences, and flag high-value payments even when both records agree.

**Local portfolio project.** All examples are fictional. Use synthetic data only. This is not a banking integration, fraud classifier or compliance system.

## Run the demo

Install **JDK 21**, **Maven 3.9+** and Git. From PowerShell or a terminal:

```sh
git clone https://github.com/mohammad-banari/bank-transaction-reconciliation.git
cd bank-transaction-reconciliation
mvn clean verify
mvn spring-boot:run
```

Open [127.0.0.1:8080](http://127.0.0.1:8080) and click **Run sample files**. No Node.js, database setup or API keys are needed. This mode uses in-memory H2; stop with Ctrl+C to clear the data.

### What to look for

The first run on an empty database reads 11 rows, saves 10 distinct source records and skips one duplicate. The dashboard shows **6 IDs · 2 matched · 4 exceptions · 1 value alert**. Alerts overlap with reconciliation outcomes.

| Transaction | Expected result | Why |
| --- | --- | --- |
| TX-101 | Matched | 240 and 240.00 represent the same amount |
| TX-102 | Matched + review | Exactly at the default €10,000 threshold |
| TX-103 | Mismatch | €125.50 vs €120.50; the repeated ledger row is ignored |
| TX-104 | Mismatch | Different dates and statuses |
| TX-105 | Ledger only | Missing from settlement |
| TX-106 | Settlement only | Missing from ledger |

Select **Monthly**. March has a **+€5.00** difference and April **−€55.00**. Only completed payments contribute, on each source's own booking date. Difference is ledger minus settlement. Days with no completed payments on either side are omitted.

Click **Run sample files** again: 0 new records, 11 duplicates, unchanged totals. Search by transaction or account, filter by outcome or value alert, and export the filtered comparison across all pages. Filters do not change the summary or period totals.

## Persistent MySQL with Docker

With Docker Desktop running, use these PowerShell commands in the repository instead of starting Maven locally. The first command creates a local, ignored `.env` only if one does not exist.

```powershell
if (!(Test-Path .env)) { "DB_PASSWORD=$([guid]::NewGuid().ToString('N'))" | Set-Content -Encoding ascii .env }
docker compose up --build
```

Open the same local URL. The image build runs the H2 tests. MySQL 8.4 uses a named volume and has no published host port. Stop with `docker compose down`; keep the original password for subsequent starts with this volume. To change the alert threshold, set `REVIEW_THRESHOLD=5000.00` in `.env` for Compose or `$env:REVIEW_THRESHOLD="5000.00"` before starting Maven. Restart to apply. Never commit credentials.

## Import contract

Download the example [ledger](src/main/resources/static/samples/ledger.csv) and [settlement](src/main/resources/static/samples/settlement.csv). Both must be UTF-8 CSVs with this header in this order and 1–5,000 data records per file (maximum 2 MB each).

```csv
transaction_id,account_id,date,amount,status
TX-200,AC-01,2026-04-03,45.90,COMPLETED
```

- IDs: 1–40 uppercase ASCII letters, digits, underscores or hyphens; start with a letter or digit.
- Booking date: valid YYYY-MM-DD, year 1000–9999. No time zones.
- Amount: positive EUR, up to 14 integer digits and two fractional digits. No currency symbols or grouping. No rounding.
- Status: `COMPLETED`, `PENDING` or `FAILED`. The threshold applies to all statuses on either side.
- Imports are **append-only**. Both files are validated before saving. One transaction covers both sources. A repeated (source, transaction ID) with identical normalized values is skipped. Different values for the same key reject both files. This is not an update endpoint for changing statuses.

## REST API

```powershell
curl.exe -H "X-Ledger-Check: 1" -F "ledger=@src/main/resources/static/samples/ledger.csv" -F "settlement=@src/main/resources/static/samples/settlement.csv" http://127.0.0.1:8080/api/imports
curl.exe http://127.0.0.1:8080/api/report
```

Use `curl` instead of `curl.exe` on macOS/Linux. POST requires both multipart fields and the custom header. It returns inserted and duplicate counts. Invalid CSV returns 400; conflicting IDs return 409. GET returns the threshold, comparison rows with both payments, differing field names, review flags, daily and monthly totals. Money is serialized as decimal strings.

## How it works

- [PaymentCsv](src/main/java/dev/banari/recon/PaymentCsv.java) parses quoted CSV with Apache Commons CSV and validates individual records.
- [PaymentStore](src/main/java/dev/banari/recon/PaymentStore.java) uses Spring JDBC batch inserts and a [composite primary key](src/main/resources/schema.sql). If concurrent inserts collide, retry the pair after checking the conflict.
- [Reconciliation](src/main/java/dev/banari/recon/Reconciliation.java) compares the union of IDs in a single database snapshot. Java BigDecimal and SQL DECIMAL(16,2) avoid binary floating-point errors.
- [ReconciliationApi](src/main/java/dev/banari/recon/ReconciliationApi.java) serves JSON to a plain [JavaScript dashboard](src/main/resources/static/app.js).

## Tests and scope

`mvn clean verify` runs the [JUnit / MockMvc integration tests](src/test/java/dev/banari/recon/ReconciliationApiTest.java), including malformed CSVs, rollback on a second-file conflict, replay safety, threshold equality and period totals. The [CI definition](.github/workflows/verify.yml) also runs the suite against a fresh MySQL service. Only use a fresh, disposable database for TEST_DB_URL, TEST_DB_USER and TEST_DB_PASSWORD.

This is a single-user local demo with a shared dataset, no login and no audit trail. It loads the full book into memory per operation. Do not expose it publicly or upload real financial records. Production work would require authenticated access, authorization, managed secrets, immutable audit history, source-specific lifecycle rules, migrations and bounded server-side queries.
