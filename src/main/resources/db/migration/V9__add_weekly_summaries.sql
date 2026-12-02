ALTER TABLE bot_users ADD COLUMN weekly_summaries_enabled BOOLEAN NOT NULL DEFAULT TRUE;

CREATE TABLE weekly_summary_deliveries (
    telegram_user_id BIGINT NOT NULL REFERENCES bot_users(telegram_user_id) ON DELETE CASCADE,
    week_end DATE NOT NULL CHECK (EXTRACT(ISODOW FROM week_end) = 7),
    sent_at TIMESTAMP WITH TIME ZONE,
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at TIMESTAMP WITH TIME ZONE NOT NULL,
    claim_token UUID,
    PRIMARY KEY (telegram_user_id, week_end)
);
