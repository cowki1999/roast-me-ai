-- The video pipeline and the reservation-based budget ledger are retired.
-- LLM cost tracking gets its own table when the LLM is connected.
DROP TABLE stub_video_submissions;
DROP TABLE roast_jobs;
DROP TABLE cost_entries;
DROP TABLE budget_reservations;
DROP TABLE generation_slot;
ALTER TABLE progress_logs DROP COLUMN request_video;
ALTER TABLE idempotency_keys DROP COLUMN video_decision;
ALTER TABLE roasts DROP COLUMN response_status;
