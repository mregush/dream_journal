-- A report covers seven days ending on its configured delivery day.
ALTER TABLE weekly_summary_deliveries
    DROP CONSTRAINT weekly_summary_deliveries_week_end_check;
