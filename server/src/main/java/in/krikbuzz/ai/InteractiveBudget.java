package in.krikbuzz.ai;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
record InteractiveBudget(JdbcClient db,
        @Value("${MODERATION_REQUESTS_PER_DAY:30}") int moderation,
        @Value("${QUESTION_REQUESTS_PER_DAY:10}") int questions) {
    boolean admit(AiService.Work job) {
        int cap = switch (job) {
            case MODERATION -> moderation;
            case QUESTION -> questions;
            default -> -1; // Background queues reserve their budgets at claim time.
        };
        if (job == AiService.Work.COMMENTARY || job == AiService.Work.SUMMARY) return true;
        return cap > 0 && db.sql("""
                INSERT INTO krikbuzz.interactive_budget AS b VALUES ((now() AT TIME ZONE 'UTC')::date,?,1)
                ON CONFLICT(day,workload) DO UPDATE SET requests=b.requests+1 WHERE b.requests<?
                """).params(job.name(),cap).update() == 1;
    }
}
