-- One row per attempt to generate a roast with an LLM, kept even when the
-- report it answered is deleted. Costs are in micro USD.
CREATE TABLE llm_calls (
 id uuid PRIMARY KEY,
 user_id uuid NOT NULL REFERENCES users(id),
 purpose text NOT NULL,
 model text NOT NULL,
 prompt_version text NOT NULL,
 outcome text NOT NULL CHECK(outcome IN ('OK','INVALID','REFUSED','FAILED')),
 input_tokens integer NOT NULL CHECK(input_tokens>=0),
 output_tokens integer NOT NULL CHECK(output_tokens>=0),
 cost_micro_usd bigint NOT NULL CHECK(cost_micro_usd>=0),
 cost_estimated boolean NOT NULL,
 latency_ms integer NOT NULL CHECK(latency_ms>=0),
 error_code text,
 created_at timestamptz NOT NULL
);
CREATE INDEX llm_calls_spend ON llm_calls(user_id, created_at);

ALTER TABLE roasts ADD COLUMN emotion text;
ALTER TABLE roasts ADD COLUMN safety_flag text CHECK(safety_flag IN ('OK','CONCERN'));
ALTER TABLE roasts ADD COLUMN llm_call_id uuid REFERENCES llm_calls(id);
