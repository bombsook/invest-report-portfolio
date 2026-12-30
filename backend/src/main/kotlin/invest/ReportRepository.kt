package invest

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import com.fasterxml.jackson.databind.ObjectMapper
import invest.PortfolioCalculator.Holding

@Repository
open class ReportRepository(private val db: JdbcTemplate, private val json: ObjectMapper, private val catalog:Catalog) {
    open fun customers(month:String,customerId: Int? = null): List<Customer> = db.query(
        "SELECT id,name FROM users WHERE role='CUSTOMER' AND id=COALESCE(?::int,id) ORDER BY id", { row, _ ->

        val id = row.getInt("id")
        val holdings = db.query("""
            SELECT h.symbol,h.shares,a.price AS opening,b.price AS closing
            FROM monthly_holdings h
            JOIN market_periods m ON m.month=h.month AND m.month=?
            JOIN prices a ON a.symbol=h.symbol AND a.price_date=m.opening
            JOIN prices b ON b.symbol=h.symbol AND b.price_date=m.closing
            WHERE h.customer_id=? ORDER BY h.symbol
        """, { r, _ -> Holding(r.getString("symbol"), r.getInt("shares"),
             r.getString("opening"),r.getString("closing")) }, month,id)
        Customer(id,row.getString("name"),holdings,catalog.profiles().single { it.id==id })
    },customerId)

    open fun closing(month:String) = db.query("SELECT closing FROM market_periods WHERE month=?",
        { row,_ -> row.getDate(1).toString() },month).singleOrNull()

    open fun list() = db.query("SELECT content FROM reports ORDER BY month DESC,customer_id") {
        r, _ -> json.readValue(r.getString(1),Report::class.java)
    }

    open fun approvedFor(id: Int): List<Report> =
        db.query("SELECT content FROM reports WHERE customer_id=? AND status='APPROVED' ORDER BY month DESC",
            { row, _ -> json.readValue(row.getString(1), Report::class.java) }, id)

    open fun lockDraft(id: Int, month: String): Report? =
        db.query("""SELECT content FROM reports WHERE customer_id=? AND month=?
                    AND status='DRAFT' FOR UPDATE""",
            { row, _ -> json.readValue(row.getString(1), Report::class.java) }, id, month).singleOrNull()

    open fun update(report: Report) {
        db.update("UPDATE reports SET content=?,status=?,updated_at=now() WHERE customer_id=? AND month=?",
            json.writeValueAsString(report), report.status, report.customerId, report.month)
    }

    open fun audit(event: String, id: Int, month:String) {
        db.update("INSERT INTO audit_logs(event,customer_id,month) VALUES (?,?,?)", event, id,month)
    }

    open fun save(report: Report): Boolean =
        db.update("""
            INSERT INTO reports(customer_id,month,status,content) VALUES (?,?,?,?)
            ON CONFLICT(customer_id,month) DO UPDATE SET content=excluded.content, updated_at=now()
            WHERE reports.status='DRAFT'
        """,report.customerId,report.month,report.status,json.writeValueAsString(report)) == 1
}
