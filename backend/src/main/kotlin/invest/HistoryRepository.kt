package invest

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository

@Repository
open class HistoryRepository(private val db: JdbcTemplate) {
    open fun recent(month:String): History =
        History(
            db.query("SELECT source,status,created_at FROM collection_runs WHERE month=? ORDER BY id DESC LIMIT 8", { r,_ ->
                Run(r.getString(1),r.getString(2),r.getTimestamp(3)?.toInstant())
            },month),
            db.query("SELECT event,customer_id,created_at FROM audit_logs WHERE month=? ORDER BY id DESC LIMIT 10", { r,_ ->
                Event(r.getString(1),r.getObject(2) as Int?,r.getTimestamp(3)?.toInstant())
            },month),
            db.query("SELECT symbol,price_date,price,source FROM prices p JOIN market_periods m ON p.price_date IN (m.opening,m.closing) WHERE m.month=? AND (m.universe IS NULL OR strpos(','||m.universe,','||p.symbol||'=')>0) ORDER BY symbol,price_date", { r,_ ->
                Price(r.getString(1),r.getDate(2).toLocalDate(),r.getBigDecimal(3),r.getString(4))
            },month),
            db.query("SELECT collected_at FROM market_periods WHERE month=?", { r,_ -> r.getTimestamp(1).toInstant() },month).singleOrNull()
        )
}
