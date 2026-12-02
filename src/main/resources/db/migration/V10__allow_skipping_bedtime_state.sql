-- Empty choices with no custom text represent a skipped answer.
ALTER TABLE sleep_entries DROP CONSTRAINT sleep_entries_bedtime_states_check;
ALTER TABLE sleep_entries ADD CONSTRAINT sleep_entries_bedtime_states_check CHECK (
    bedtime_states <@ ARRAY['RELAXED', 'TENSE', 'STRESS', 'TIRED', 'ANXIOUS', 'IRRITATED', 'SAD', 'HAPPY', 'SLEEPY']::TEXT[]
);
