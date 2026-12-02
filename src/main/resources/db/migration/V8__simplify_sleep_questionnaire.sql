ALTER TABLE sleep_entries ALTER COLUMN morning_rest DROP NOT NULL;

ALTER TABLE sleep_entries ADD COLUMN awakenings_at_least BOOLEAN NOT NULL DEFAULT FALSE
    CHECK (NOT awakenings_at_least OR awakenings = 5);
ALTER TABLE survey_sessions ADD COLUMN awakenings_at_least BOOLEAN NOT NULL DEFAULT FALSE
    CHECK (NOT awakenings_at_least OR awakenings = 5);

ALTER TABLE sleep_entries DROP CONSTRAINT sleep_entries_duration_range_check;
ALTER TABLE survey_sessions DROP CONSTRAINT survey_sessions_duration_range_check;
ALTER TABLE sleep_entries ADD CONSTRAINT sleep_entries_duration_range_check CHECK (duration_range IN (
    'ZERO', 'ONE_TO_TWO', 'TWO_TO_THREE', 'THREE_TO_FOUR', 'FOUR_TO_FIVE', 'FIVE_TO_SIX',
    'SIX_TO_SEVEN', 'SEVEN_TO_EIGHT', 'EIGHT_TO_NINE', 'NINE_TO_TEN', 'TEN_TO_TWELVE', 'TWELVE_PLUS',
    'ZERO_TO_THREE', 'THREE_TO_SIX', 'SIX_TO_NINE', 'NINE_PLUS'
));
ALTER TABLE survey_sessions ADD CONSTRAINT survey_sessions_duration_range_check CHECK (duration_range IN (
    'ZERO', 'ONE_TO_TWO', 'TWO_TO_THREE', 'THREE_TO_FOUR', 'FOUR_TO_FIVE', 'FIVE_TO_SIX',
    'SIX_TO_SEVEN', 'SEVEN_TO_EIGHT', 'EIGHT_TO_NINE', 'NINE_TO_TEN', 'TEN_TO_TWELVE', 'TWELVE_PLUS',
    'ZERO_TO_THREE', 'THREE_TO_SIX', 'SIX_TO_NINE', 'NINE_PLUS'
));

-- Preserve answers while moving unfinished forms past the removed question.
UPDATE survey_sessions SET step = CASE WHEN step = 'MORNING_REST' THEN 'DREAMS' ELSE step END,
    revision = revision + 1, prompt_message_id = NULL;
ALTER TABLE survey_sessions DROP COLUMN paused;
ALTER TABLE survey_sessions DROP CONSTRAINT survey_sessions_step_check;
ALTER TABLE survey_sessions ADD CONSTRAINT survey_sessions_step_check CHECK (step IN (
    'QUALITY', 'DURATION', 'AWAKENINGS', 'BEDTIME_STATES', 'ACTIVITIES', 'DREAMS', 'COMMENT', 'REVIEW', 'EDIT'
));
