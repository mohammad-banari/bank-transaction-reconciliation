# bank-transaction-reconciliation

Ledger Check compares a EUR ledger against a settlement file using Java 21, Spring Boot and SQL. Use synthetic data only.

Run `mvn clean verify` then `mvn spring-boot:run`. See `/api/report` for the report. Sample CSVs are in `src/main/resources/static/samples`.
