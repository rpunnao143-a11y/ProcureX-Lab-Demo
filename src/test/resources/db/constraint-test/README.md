# Accepted-bid uniqueness test migration

`V001__accepted_bid_per_tender.sql` is test-only and is intended exclusively for
the disposable MySQL database `procurex_constraint_test`. It is not run
automatically by the application or by the integration test profile.

## Optional rollback

Rollback is optional and should be considered only when removing the DB-2 test
constraint from the disposable schema. Confirm the target database before
running either statement. Never run this rollback against `procurex_db` or any
production database.

Run the statements in this order, after confirming both objects exist:

```sql
DROP INDEX uq_bids_one_accepted_per_tender
    ON procurex_constraint_test.bids;

ALTER TABLE procurex_constraint_test.bids
    DROP COLUMN accepted_tender_id;
```

The rollback removes only the test index and generated column. It does not
delete bid or tender rows. The constraint-test profile uses
`spring.jpa.hibernate.ddl-auto=validate`, so it will require the migration
objects to exist again before that profile can start if this optional rollback
is performed.
