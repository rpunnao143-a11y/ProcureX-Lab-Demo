-- This migration is exclusively for procurex_constraint_test and is not auto-run.
-- The verified bids.tender_id type is signed BIGINT NOT NULL on MySQL 8.4.13.
ALTER TABLE procurex_constraint_test.bids
    ADD COLUMN accepted_tender_id BIGINT
        GENERATED ALWAYS AS (
            CASE
                WHEN status = 'ACCEPTED' THEN tender_id
                ELSE NULL
            END
        ) VIRTUAL;

CREATE UNIQUE INDEX uq_bids_one_accepted_per_tender
    ON procurex_constraint_test.bids (accepted_tender_id);
