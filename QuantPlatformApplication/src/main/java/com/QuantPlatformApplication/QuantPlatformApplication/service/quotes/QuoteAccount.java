package com.QuantPlatformApplication.QuantPlatformApplication.service.quotes;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.time.Instant;
import java.sql.Timestamp;

@Component
class QuoteAccount {
    private final JdbcTemplate db;
    QuoteAccount(JdbcTemplate db) { this.db = db; }

    record Equity(double balance, double peak, double dailyLoss) {}

    Equity equity(double initial, double initialPeak, Instant midnight) {
        return db.queryForObject("""
            WITH closed AS (
                SELECT id, closed_at, (outcome ->> 'realized_pnl')::float8 AS pnl
                FROM trade_logs WHERE user_id = 0 AND status = 'CLOSED'
            ), curve AS (
                SELECT *, SUM(pnl) OVER (ORDER BY closed_at, id) AS cumulative FROM closed
            )
            SELECT COALESCE(SUM(pnl), 0), COALESCE(MAX(cumulative), 0),
                   COALESCE(SUM(GREATEST(-pnl, 0)) FILTER (WHERE closed_at >= ?), 0),
                   COUNT(*) FILTER (WHERE pnl IS NULL OR closed_at IS NULL) FROM curve
            """, (rs, row) -> {
                if (rs.getLong(4) != 0) throw new IllegalStateException("Incomplete closed paper trade");
                return new Equity(initial + rs.getDouble(1), Math.max(Math.max(initialPeak, initial), initial + rs.getDouble(2)), rs.getDouble(3));
            }, Timestamp.from(midnight));
    }

    QuoteEvidence evidence() {
        return db.queryForObject("""
            SELECT COUNT(*), COUNT(*) FILTER (WHERE net > 0), COALESCE(SUM(net),0), COALESCE(SUM(r),0)
              FROM (SELECT (outcome ->> 'realized_pnl')::float8 AS net, (outcome ->> 'realized_r')::float8 AS r
                    FROM trade_logs WHERE user_id = 0 AND status = 'CLOSED'
                    AND explanation ->> 'quote_policy' = ? ORDER BY closed_at DESC, id DESC LIMIT 100) recent
            """, (rs,n) -> new QuoteEvidence(rs.getInt(1), rs.getInt(2), rs.getDouble(3), rs.getDouble(4)), QuoteRiskPlan.VERSION);
    }
}
