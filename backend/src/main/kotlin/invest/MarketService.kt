package invest

import java.time.*
import java.util.concurrent.TimeoutException
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.bind.annotation.*
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Component

val newYork: ZoneId = ZoneId.of("America/New_York")
fun currentMonth() = YearMonth.now(newYork).toString()
fun period(value: String): YearMonth {
    val month = runCatching { YearMonth.parse(value) }.getOrNull()
    require(month != null && month >= YearMonth.of(2007,5) && month <= YearMonth.now(newYork))
    return month
}

fun cutoff(month: YearMonth, now: ZonedDateTime = ZonedDateTime.now(newYork)): LocalDate {
    val last = now.toLocalDate().minusDays(if (now.toLocalTime() < LocalTime.of(closeHour(now.toLocalDate()),15)) 1 else 0)
    return minOf(last,month.atEndOfMonth())
}

data class MarketView(val prices: List<Price>, val collectedAt: Instant, val customers:List<Customer>, val templates:List<Report>)

@Service
class MarketService(
    private val ops:Ops, private val collector: MarketCollector, private val catalog:Catalog, private val reports:ReportService,
    private val repository: MarketRepository,
    private val tx: TransactionTemplate
) {
    private val analyses=linkedMapOf<String,com.fasterxml.jackson.databind.JsonNode>()

    @Synchronized
    fun analyze(month:String,items:List<Etf>):com.fasterxml.jackson.databind.JsonNode {
        validateCatalog(items)
        val end=cutoff(period(month)).toString()
        val symbols=eligible(items,month).map { it.symbol }
        val key=end+":"+symbols.joinToString()
        analyses[key]?.let { return it }
        try {
            val result=collector.analyze(end,symbols)
            if(analyses.size>=10)analyses.remove(analyses.keys.first())
            analyses[key]=result
            return result
        }catch(e:Exception){throw CollectionFailed("ANALYSIS_FAILED")}
    }

    private val previews = linkedMapOf<String, MarketView>()

    private fun validate(s: Snapshot, month: String,items:List<Etf>) {
        val ym = period(month)
        val days = s.quotes.map { LocalDate.parse(it.day) }.distinct().sorted()
        require(days.size == 2 && YearMonth.from(days.first()) == ym.minusMonths(1)
            && YearMonth.from(days.last()) == ym && days.last() <= cutoff(ym))
        val symbols=items.map { it.symbol }.toSet()
        val expected = symbols.flatMap { symbol -> days.map { symbol to it.toString() } }
        require(s.quotes.size == expected.size && s.quotes.map { it.symbol to it.day }.toSet() == expected.toSet())
        require(s.quotes.all { it.price.signum()>0 })
        require(s.positions.keys==catalog.profiles().map { it.id }.toSet() && s.positions.values.all { p ->
            "SPY" in p && p.all { it.key in symbols && it.value>0 }
        })
    }

    private fun view(s:Snapshot,month:String):MarketView {
        val prices=s.quotes.map { Price(it.symbol,LocalDate.parse(it.day),it.price,"Yahoo Finance") }
        val bySymbol=s.quotes.groupBy { it.symbol }
        val customers=catalog.profiles().mapIndexed { i,profile ->
            val holdings=s.positions.getValue(profile.id).toSortedMap().map { (symbol,n) ->
                val q=bySymbol.getValue(symbol).sortedBy { it.day }
                PortfolioCalculator.Holding(symbol,n,q.first().price.toPlainString(),q.last().price.toPlainString())
            }
            Customer(profile.id,"고객 "+('A'+i),holdings,profile)
        }
        val closing=s.quotes.maxOf { it.day }
        return MarketView(prices,Instant.now(),customers,customers.map { reports.compose(it,month,closing) })
    }

    // Public simulations never update the administrator's holdings or audit history.
    @Synchronized
    fun preview(month:String, overrides:List<Etf>?=null):MarketView {
        period(month)
        val all=overrides ?: catalog.all()
        validateCatalog(all)
        val items=eligible(all,month)
        val key=month+":"+universe(items)
        previews[key]?.let { if(it.collectedAt.isAfter(Instant.now().minusSeconds(60)))return it }
        try {
            val s=collector.preview(month,items,catalog.profiles())
            validate(s,month,items)
            if(previews.size>=32)previews.remove(previews.keys.first())
            return view(s,month).also { previews[key]=it }
        }catch(e:Exception){throw CollectionFailed("SOURCE_ERROR")}
    }

    @Synchronized
    fun scheduled(now:ZonedDateTime,source:String):String {
        if(!due(now))return "SKIPPED"
        return runSession(now.toLocalDate(),source)
    }

    @Synchronized
    fun runSession(day:LocalDate,source:String):String {
        val month=YearMonth.from(day).toString()
        if(repository.latestStatus(month)=="SUCCESS" && repository.matches(month) &&
            ops.db.queryForList("select closing from market_periods where month=?",LocalDate::class.java,month).singleOrNull()==day)
            return "DUPLICATE"
        val key=day.toString()+":"+universe(eligible(catalog.all(),month))
        val locked=ops.db.update("""insert into market_jobs(job_key) values (?)
            on conflict(job_key) do update set started=now() where not market_jobs.completed
            and market_jobs.started<now()-interval '5 minutes'""",key)
        if(locked==0)return "DUPLICATE"
        try{
            collect(month,source)
            ops.db.update("update market_jobs set completed=true where job_key=?",key)
            return "SUCCESS"
        }catch(e:Exception){
            ops.db.update("delete from market_jobs where job_key=?",key)
            throw e
        }
    }

    @Synchronized
    fun collect(month: String,source:String="MANUAL"): Snapshot {
        period(month)
        var problem = "SOURCE_ERROR"
        var details=emptyMap<String,String>()
        try {
            val items=eligible(catalog.all(),month)
            details=items.associate{it.symbol to "UNKNOWN"}
            val snapshot = collector.fetch(month,items,catalog.profiles())
            problem = "INVALID_DATA"
            store(snapshot,month,items)
            previews.clear()
            analyses.clear()
            runCatching { ops.finish(month,source,"SUCCESS",snapshot.details) }.onFailure { org.slf4j.LoggerFactory.getLogger(javaClass).error("Unable to notify for {}",month,it) }
            return snapshot
        } catch (e: Exception) {
            if (e is TimeoutException) problem = "TIMEOUT"
            repository.record("Yahoo Finance", problem,month)
            ops.finish(month,source,problem,(e as? FailedSymbols)?.details ?: details)
            throw CollectionFailed(problem)
        }
    }

    fun store(s:Snapshot, month:String = s.quotes.maxOf { it.day }.take(7),items:List<Etf> = eligible(catalog.all(),month)){
        validate(s,month,items)
        tx.executeWithoutResult {
            repository.replace(s,month,items)
            repository.record("Yahoo Finance", "SUCCESS",month)
        }
    }
}

@RestController
class PreviewMarketController(private val market: MarketService) {
    @PostMapping("/api/market/analysis")
    fun analysis(@RequestParam month:String,@RequestBody items:List<Etf>) = market.analyze(month,items)

    @PostMapping("/api/market/preview")
    fun preview(@RequestParam month:String,@RequestBody items:List<Etf>) = market.preview(month,items)

    @ExceptionHandler(IllegalArgumentException::class)
    @ResponseStatus(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY)
    fun invalid()=mapOf("error" to "기준월과 종목을 확인하세요.")

    @GetMapping("/api/market")
    fun quotes(@RequestParam month:String) = market.preview(month)
}

@Component
@ConditionalOnProperty(name=["market.schedule"], havingValue="true", matchIfMissing=true)
class MarketSchedule(private val market: MarketService) {
    private val log = org.slf4j.LoggerFactory.getLogger(javaClass)
    @Scheduled(initialDelay=5000)
    fun catchUp(){
        val now=ZonedDateTime.now(newYork)
        if(now.year !in 2026..2028)return
        val today=now.toLocalDate()
        val last=previousSession(if(due(now))today else today.minusDays(1))
        val days=mutableSetOf<LocalDate>()
        if(today.dayOfMonth<=4)days.add(previousSession(today.withDayOfMonth(1).minusDays(1)))
        days.add(last)
        for(day in days)try{market.runSession(day,"STARTUP")}catch(e:CollectionFailed){log.warn("Catch up failed for {}",day)}
    }

    @Scheduled(cron="0 30 13,16 * * MON-FRI", zone="America/New_York")
    fun afterClose() {
        try { market.scheduled(ZonedDateTime.now(newYork),"AUTO") }
        catch(e:CollectionFailed){log.warn("Market update failed: {}",e.message)}
    }
}
