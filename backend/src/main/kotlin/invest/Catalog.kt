package invest

import org.springframework.stereotype.Repository
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.web.bind.annotation.*
import org.springframework.web.server.ResponseStatusException
import org.springframework.http.HttpStatus
import org.springframework.transaction.annotation.Transactional

data class Etf(val symbol:String, val name:String, val category:String, val active:Boolean, val firstMonth:String)
data class Profile(val id:Int, val label:String, val targets:Map<String,Int>)
data class EtfChange(val symbol:String, val name:String, val category:String, val active:Boolean, val create:Boolean)
val categories = listOf("주식","채권","원자재","부동산","현금성")
fun eligible(items:List<Etf>, month:String) = items.filter { it.active && it.firstMonth <= month }.sortedBy { it.symbol }
fun universe(items:List<Etf>) = items.sortedBy { it.symbol }.joinToString(",") { it.symbol+"="+it.category }
fun validateCatalog(items:List<Etf>) {
    require(items.size in 1..40 && items.distinctBy { it.symbol }.size==items.size)
    require(items.any { it.symbol=="SPY" && it.category=="주식" && it.active && it.firstMonth=="1993-02" })
    require(items.all { it.symbol.matches(Regex("[A-Z][A-Z0-9-]{0,11}")) &&
        it.name.isNotBlank() && it.name.length<=80 && it.category in categories &&
        it.firstMonth.matches(Regex("[0-9]{4}-(0[1-9]|1[0-2])")) })
}

@Repository
open class Catalog(private val ops:Ops,private val db:JdbcTemplate,private val collector: MarketCollector) {
    open fun all() = db.query("SELECT * FROM etf_master ORDER BY symbol") { r,_ ->
        Etf(r.getString("symbol"),r.getString("name"),r.getString("category"),r.getBoolean("active"),r.getString("first_month"))
    }
    open fun profiles() = db.query("SELECT * FROM investor_profiles ORDER BY customer_id") { r,_ ->
        Profile(r.getInt(1),r.getString(2),categories.mapIndexed { index,c -> c to r.getInt(index+3) }.toMap())
    }
    open fun change(items:List<Etf>, change:EtfChange):List<Etf> {
        validateCatalog(items)
        val symbol=change.symbol.trim().uppercase()
        val old=items.find { it.symbol==symbol }
        if(change.create != (old==null))throw ResponseStatusException(HttpStatus.CONFLICT)
        val item=Etf(symbol,change.name.trim(),change.category,change.active,old?.firstMonth ?: "2000-01")
        val rest=items.filterNot { it.symbol==symbol }
        validateCatalog(rest+item)
        val verified=if(old!=null) item else item.copy(firstMonth=collector.lookup(symbol))
        return (rest+verified).sortedBy { it.symbol }
    }

    @Transactional
    open fun save(change:EtfChange):List<Etf> {
        db.execute("LOCK TABLE etf_master IN SHARE ROW EXCLUSIVE MODE")
        val prior=all().find{it.symbol==change.symbol}
        ops.log("ETF",change.symbol,prior?.let{"${it.category} / ${it.active}"},"${change.category} / ${change.active}")
        val items=change(all(),change)
        val e=items.single { it.symbol==change.symbol.trim().uppercase() }
        db.update("""INSERT INTO etf_master(symbol,name,category,active,first_month) VALUES (?,?,?,?,?)
            ON CONFLICT(symbol) DO UPDATE SET name=excluded.name,category=excluded.category,active=excluded.active""",
            e.symbol,e.name,e.category,e.active,e.firstMonth)
        return items
    }
}

data class TrialEdit(val items:List<Etf>,val change:EtfChange)
@RestController
@RequestMapping("/api")
class CatalogController(private val access:AccessService, private val catalog:Catalog) {
    @GetMapping("/etfs")
    fun all()=catalog.all()

    @PostMapping("/etfs/preview")
    fun preview(@RequestBody edit:TrialEdit)=catalog.change(edit.items,edit.change)

    @PostMapping("/admin/etfs")
    @io.swagger.v3.oas.annotations.security.SecurityRequirement(name="ReportKey")
    fun save(@RequestHeader("X-Report-Key",required=false) key:String?,@RequestBody change:EtfChange):List<Etf>{
        access.admin(key)
        return catalog.save(change)
    }

    @ExceptionHandler(IllegalArgumentException::class)
    @ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
    fun invalid()=mapOf("error" to "ETF 코드, 이름, 자산군과 SPY 설정을 확인하세요.")
}
