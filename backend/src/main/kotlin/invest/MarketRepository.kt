package invest

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository

@Repository
open class MarketRepository(private val db: JdbcTemplate, private val catalog:Catalog) {
    open fun matches(month:String) = db.queryForList("SELECT universe FROM market_periods WHERE month=?",String::class.java,month)
        .singleOrNull()==universe(eligible(catalog.all(),month))

    open fun latestStatus(month:String): String? =
        db.queryForList("SELECT status FROM collection_runs WHERE month=? ORDER BY id DESC LIMIT 1", String::class.java,month).firstOrNull()

    open fun record(source: String, status: String, month:String) {
        db.update("INSERT INTO collection_runs(source,status,month) VALUES (?,?,?)", source, status, month)
    }

    open fun replace(s: Snapshot, month:String,items:List<Etf>) {
        db.execute("LOCK TABLE etf_master IN SHARE MODE")
        require(items==eligible(catalog.all(),month))
        db.update("""INSERT INTO market_periods(month,opening,closing,collected_at,universe)
          VALUES (?,?::date,?::date,clock_timestamp(),?)
          ON CONFLICT(month) DO UPDATE SET opening=excluded.opening,closing=excluded.closing,
          collected_at=excluded.collected_at,universe=excluded.universe""",month,s.quotes.minOf { it.day },s.quotes.maxOf { it.day },universe(items))
        db.update("DELETE FROM monthly_holdings WHERE month=?",month)
        for((id,assets) in s.positions) for((symbol,n) in assets)
            db.update("INSERT INTO monthly_holdings VALUES (?,?,?,?)",month,id,symbol,n)
        for(q in s.quotes)
            db.update("""INSERT INTO prices VALUES (?,?::date,?,'Yahoo Finance')
             ON CONFLICT(symbol,price_date) DO UPDATE SET price=excluded.price,source=excluded.source""",q.symbol,q.day,q.price)
    }
}
