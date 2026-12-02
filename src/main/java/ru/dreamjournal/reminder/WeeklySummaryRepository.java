package ru.dreamjournal.reminder;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class WeeklySummaryRepository {

    private final JdbcClient jdbc;

    public WeeklySummaryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Long> enabledUsers() {
        return jdbc.sql("SELECT telegram_user_id FROM bot_users WHERE weekly_summaries_enabled ORDER BY telegram_user_id")
                .query(Long.class).list();
    }

    public Optional<Integer> claim(long userId, LocalDate end, Instant now, UUID token) {
        jdbc.sql("""
                INSERT INTO weekly_summary_deliveries (telegram_user_id, week_end, next_attempt_at)
                VALUES (:userId, :end, :now) ON CONFLICT DO NOTHING
                """).param("userId", userId).param("end", end).param("now", Timestamp.from(now)).update();
        return jdbc.sql("""
                UPDATE weekly_summary_deliveries SET attempts = attempts + 1, claim_token = :token,
                    next_attempt_at = :leaseEnd
                WHERE telegram_user_id = :userId AND week_end = :end AND sent_at IS NULL
                    AND next_attempt_at <= :now
                RETURNING attempts
                """).param("userId", userId).param("end", end).param("token", token)
                .param("leaseEnd", Timestamp.from(now.plusSeconds(300))).param("now", Timestamp.from(now))
                .query(Integer.class).optional();
    }

    public boolean finish(WeeklySummaryService.Delivery delivery, Instant now, boolean sent, Instant retryAt) {
        return jdbc.sql("""
                UPDATE weekly_summary_deliveries SET sent_at = :sentAt, next_attempt_at = :retryAt, claim_token = NULL
                WHERE telegram_user_id = :userId AND week_end = :end AND claim_token = :token
                """).param("userId", delivery.userId()).param("end", delivery.summary().end()).param("token", delivery.token())
                .param("sentAt", sent ? Timestamp.from(now) : null).param("retryAt", Timestamp.from(retryAt)).update() == 1;
    }
}
