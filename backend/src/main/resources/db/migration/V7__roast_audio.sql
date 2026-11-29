-- Which engine voice a voice row maps to. The 'pending' placeholder has none.
ALTER TABLE voices ADD COLUMN engine text;
ALTER TABLE voices ADD COLUMN engine_style_id integer;

-- Synthesized once per roast on first playback, then served from disk.
CREATE TABLE roast_audio (
 roast_id uuid PRIMARY KEY REFERENCES roasts(id),
 voice_id text NOT NULL REFERENCES voices(id),
 file_key text NOT NULL,
 duration_ms integer NOT NULL CHECK(duration_ms>=0),
 mouth jsonb NOT NULL,
 created_at timestamptz NOT NULL
);

-- Keita's voice, chosen 2026-11-29 from listening samples: VOICEVOX 黒沢冴白 (style 100, ノーマル).
-- Bundled engine policy: usable commercially and non-commercially with the credit below.
INSERT INTO voices(id,name,credit_text,is_active,engine,engine_style_id)
VALUES ('voicevox-100','黒沢冴白','VOICEVOX:黒沢冴白',true,'voicevox',100);
INSERT INTO persona_voices VALUES ('rival','voicevox-100');
UPDATE personas SET default_voice_id='voicevox-100' WHERE id='rival';
UPDATE user_settings SET voice_id='voicevox-100';
