package invest

import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.web.servlet.*
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.web.bind.annotation.*

// Only on the test classpath. No OpenAPI annotations or manual specification.
@RestController
class DocumentationProbe {
    data class ProbeResult(val revision:Int)

    @GetMapping("/api/test-only/probe")
    fun probe(@RequestParam("revision") revision:Int) = ProbeResult(revision)
}

@SpringBootTest(properties=["market.schedule=false","OPS_WRITER=writer-test-xxxx","OPS_APPROVER=approver-test-xx","OPS_SCHEDULER=schedule-test-xx","REPORT_KEYS=admin-test-xxxxx,alice-test-xxxxx,bob-test-xxxxxxx,carol-test-xxxxx,delta-test-xxxxx,ellen-test-xxxxx"])
@AutoConfigureMockMvc
@org.springframework.transaction.annotation.Transactional
class ReportTest {
    @Autowired lateinit var mvc:MockMvc
    @Autowired lateinit var db:JdbcTemplate
    @Autowired lateinit var ops:Ops
    @Autowired lateinit var market:MarketService
    @Autowired lateinit var reportService: ReportService
    @Autowired lateinit var mapper: com.fasterxml.jackson.databind.ObjectMapper
    @org.springframework.test.context.bean.override.mockito.MockitoBean
    lateinit var timely: TimelyClient
    @org.springframework.test.context.bean.override.mockito.MockitoBean
    lateinit var collector: MarketCollector

    @Autowired lateinit var catalog:Catalog
    private fun threeAssets(){
        db.update("UPDATE etf_master SET active=false WHERE symbol NOT IN ('SPY','BND','GLD')")
    }

    @Test fun failuresReachAdminStreamAndKeepDetails(){
        val stream=mvc.get("/api/ops/stream"){header("X-Report-Key","admin-test-xxxxx")}
            .andExpect{request{asyncStarted()}}.andReturn()
        ops.finish("2026-11","AUTO","SOURCE_ERROR",mapOf("GLD" to "NETWORK/4"))
        check(stream.response.contentAsString.contains("AUTO SOURCE_ERROR"))
        ops.finish("2026-11","MANUAL","SUCCESS",mapOf("GLD" to "OK/1"))
        check(stream.response.contentAsString.contains("MANUAL SUCCESS"))
        stream.request.asyncContext.complete()
        check(db.queryForObject("select count(*) from ops_events where after_state='GLD NETWORK/4'",Int::class.java)==1)
    }

    @Test fun opsControls(){
        val early=java.time.ZonedDateTime.parse("2026-11-27T13:30:00-05:00[America/New_York]")
        check(due(early) && !due(early.minusMinutes(1)) && !due(early.minusDays(1)))
        check(!due(early.plusDays(1)))
        check(expectedDates(java.time.YearMonth.of(2026,11),early.toLocalDate())==listOf("2026-10-30","2026-11-27"))
        db.update("delete from market_periods where month='2026-11'")
        val key=early.toLocalDate().toString()+":"+universe(eligible(catalog.all(),"2026-11"))
        db.update("insert into market_jobs(job_key,completed) values (?,true)",key)
        check(market.scheduled(early,"AUTO")=="DUPLICATE")
        mvc.get("/api/ops/audit"){header("X-Report-Key","writer-test-xxxx")}.andExpect{status{isForbidden()}}
        mvc.post("/api/ops/run"){header("X-Report-Key","admin-test-xxxxx")}.andExpect{status{isForbidden()}}
        mvc.get("/api/ops/audit?action=DENIED"){header("X-Report-Key","admin-test-xxxxx")}.andExpect{
            status{isOk()};jsonPath("$[0].action"){value("DENIED")}
        }
        mvc.get("/api/ops/status"){header("X-Report-Key","admin-test-xxxxx")}.andExpect{status{isOk()}}
    }

    @Test fun missingGldPreservesPricesAndBlocksReportsUntilRecovery() {
        threeAssets()
        val quotes = listOf("SPY", "BND", "GLD").flatMap { symbol ->
            listOf("2026-10-30", "2026-11-30").map { Quote(symbol, it, 100.toBigDecimal()) }
        }
        val snapshot = Snapshot(quotes, listOf(1,2,3,5,6).associateWith { mapOf("SPY" to it) })
        val missingGld = quotes.filterNot { it.symbol == "GLD" && it.day == "2026-11-30" }
        org.mockito.Mockito.`when`(collector.fetch("2026-11",eligible(catalog.all(),"2026-11"),catalog.profiles()))
            .thenReturn(snapshot)
            .thenReturn(snapshot.copy(quotes = missingGld))
            .thenReturn(snapshot)
            .thenAnswer { throw java.util.concurrent.TimeoutException() }
            .thenAnswer { throw java.io.IOException() }
            .thenReturn(snapshot)
        fun collect() = mvc.post("/api/admin/collect?month=2026-11") {
            header("X-Report-Key", "admin-test-xxxxx")
        }
        fun report(path:String, body:String) = mvc.post("/api/admin/reports/$path?month=2026-11") {
            header("X-Report-Key", if(path=="review")"approver-test-xx" else "admin-test-xxxxx")
            contentType=MediaType.APPLICATION_JSON
            content=body
        }
        val generate = """{"customerId":2}"""
        val approve = """{"customerId":1,"approve":true}"""
        db.update("DELETE FROM reports WHERE customer_id IN (1,2)")
        fun latest() = db.queryForObject("SELECT status FROM collection_runs ORDER BY id DESC LIMIT 1", String::class.java)
        collect().andExpect { status { isOk() }; jsonPath("$.quotes.length()") { value(6) } }
        check(latest() == "SUCCESS")
        val before = db.queryForList("SELECT * FROM prices ORDER BY symbol,price_date")
        check(before.size == 6)
        report("generate", """{"customerId":1}""").andExpect { status { isOk() } }
        collect().andExpect { status { isUnprocessableEntity() } }
        check(latest() == "INVALID_DATA")
        check(db.queryForObject("select before_state from ops_events where action='COLLECT' order by id desc limit 1",String::class.java)=="INVALID_DATA")
        check(before == db.queryForList("SELECT * FROM prices ORDER BY symbol,price_date"))
        report("generate", generate).andExpect { status { isConflict() } }
        report("review", approve).andExpect { status { isConflict() } }
        check(db.queryForList("SELECT status FROM reports WHERE customer_id IN (1,2)", String::class.java) == listOf("DRAFT"))
        collect().andExpect { status { isOk() } }
        report("generate", generate).andExpect { status { isOk() } }
        report("review", approve).andExpect { status { isOk() } }
        for (failure in listOf("TIMEOUT", "SOURCE_ERROR")) {
            collect().andExpect { status { isUnprocessableEntity() } }
            check(latest() == failure)
            check(before == db.queryForList("SELECT * FROM prices ORDER BY symbol,price_date"))
        }
        collect().andExpect { status { isOk() } }
        check(latest() == "SUCCESS")
    }
    @Test fun periodsAndClosingTime() {
        threeAssets()
        val month = java.time.YearMonth.of(2024, 12)
        val now = java.time.ZonedDateTime.of(2024,12,5,16,10,0,0,newYork)
        check(cutoff(month,now).dayOfMonth == 4)
        check(cutoff(month,now.plusMinutes(20)).dayOfMonth == 5)
        check(cutoff(month.minusMonths(1),now).toString() == "2024-11-30")
        db.update("DELETE FROM reports WHERE customer_id=1")
        fun snapshot(a:String,b:String,close:Int) = Snapshot(listOf("SPY","GLD","BND").flatMap {
            listOf(Quote(it,a,100.toBigDecimal()),Quote(it,b,close.toBigDecimal()))
        },listOf(1,2,3,5,6).associateWith { mapOf("SPY" to 1) })
        market.store(snapshot("2024-10-31","2024-11-29",100))
        reportService.generate("2024-11",1)
        reportService.review("2024-11",1,"",true,null,null)
        market.store(snapshot("2024-11-29","2024-12-04",102))
        val draft = reportService.generate("2024-12",1)!!
        check(draft.asOf == "2024-12-04" && draft.performance.portfolioPct().toInt()==2)
        market.store(snapshot("2024-11-29","2024-12-05",103))
        org.junit.jupiter.api.Assertions.assertThrows(ReportConflict::class.java) {
            reportService.review("2024-12",1,"",true,null,null)
        }
        check(reportService.approvedFor(1).single().asOf=="2024-11-29")
        check(reportService.history("2024-12").prices.size==6)
    }

    @Test fun catalogPermissionsAndProfiles(){
        check(catalog.all().size==15 && catalog.profiles().size==5)
        check(catalog.profiles().all { it.targets.values.sum()==100 })
        check(eligible(catalog.all(),"2019-12").none { it.symbol=="SGOV" })
        fun change(key:String,symbol:String,active:Boolean)=mvc.post("/api/admin/etfs"){
            header("X-Report-Key",key)
            contentType=MediaType.APPLICATION_JSON
            content="""{"symbol":"$symbol","name":"US stock","category":"주식","active":$active,"create":false}"""
        }
        change("alice-test-xxxxx","QQQ",false).andExpect { status { isForbidden() } }
        change("admin-test-xxxxx","SPY",false).andExpect { status { isUnprocessableEntity() } }
        change("admin-test-xxxxx","QQQ",false).andExpect { status { isOk() } }
        check(eligible(catalog.all(),"2026-11").size==14)
        mvc.get("/api/me/reports/5"){header("X-Report-Key","delta-test-xxxxx")}.andExpect { status { isOk() } }
        mvc.get("/api/me/reports/6"){header("X-Report-Key","delta-test-xxxxx")}.andExpect { status { isForbidden() } }
    }

    @Test fun generatedDocs() {
        mvc.get("/openapi").andExpect {
            status { isOk() }
            jsonPath("$.paths['/api/test-only/probe'].get.parameters[0].name") { value("revision") }
            jsonPath("$.components.schemas.ProbeResult.properties.revision.type") { value("integer") }
            jsonPath("$.paths['/api/health'].get.responses['200']") { exists() }
            jsonPath("$.paths['/api/admin/reports/review'].post.security[0].ReportKey") { isArray() }
            jsonPath("$.components.schemas.Review.properties.note.maxLength") { value(500) }
            jsonPath("$.components.schemas.Report.properties.performance") { exists() }
        }
        mvc.get("/openapi.yaml").andExpect { status { isOk() } }
    }
    @Test fun workflow(){
        threeAssets()
        val admin="admin-test-xxxxx"
        val alice="alice-test-xxxxx"
        fun action(path:String,body:String,key:String=admin)=mvc.post("/api/admin/reports/$path?month=2026-11"){
            header("X-Report-Key",key)
            contentType=MediaType.APPLICATION_JSON
            content=body
        }
        fun mine(path:String="")=mvc.get("/api/me/reports$path"){header("X-Report-Key",alice)}
        val generate="""{"customerId":1}"""
        val approve="""{"customerId":1,"approve":true,"note":"메모"}"""
        db.update("DELETE FROM reports WHERE customer_id=1")
        val quotes=listOf("SPY","BND","GLD").flatMap { listOf(Quote(it,"2026-10-30",100.toBigDecimal()),
            Quote(it,"2026-11-30",mapOf("SPY" to 110,"BND" to 102,"GLD" to 95).getValue(it).toBigDecimal())) }
        val snapshot=Snapshot(quotes,mapOf(1 to mapOf("SPY" to 5,"BND" to 3,"GLD" to 2),
            2 to mapOf("SPY" to 1),3 to mapOf("SPY" to 1),5 to mapOf("SPY" to 2),6 to mapOf("SPY" to 3)))
        market.store(snapshot)
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException::class.java){
            market.store(snapshot.copy(quotes=quotes.dropLast(1)))
        }
        mvc.get("/api/admin/customers").andExpect{status{isUnauthorized()}}
        action("generate",generate).andExpect{status{isOk()};jsonPath("$.performance.portfolioPct"){value(4.6)}}
        action("generate",generate).andExpect{status{isOk()}}
        action("ai","""{"customerId":1,"month":"2026-11","mode":"DRAFT"}""",alice).andExpect { status { isForbidden() } }
        for (mode in AiMode.entries) {
            val pending = action("ai","""{"customerId":1,"month":"2026-11","mode":"$mode","memo":"확실한 수익 88%"}""")
                .andExpect { request { asyncStarted() } }.andReturn()
            val response = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch(pending)).andReturn().response
            check(response.status == 200)
            val result = mapper.readTree(response.contentAsByteArray)
            check(result["source"].asText() == "MOCK" && result["text"].asText().isNotEmpty())
            if (mode == AiMode.CHECK) check(result["warnings"].size() == 2)
        }
        org.mockito.Mockito.verifyNoInteractions(timely)
        val simulatedLive = AiService(ops,reportService, timely, mapper, "live")
        org.mockito.Mockito.`when`(timely.complete(org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any<(String) -> Unit>() ?: {})).thenAnswer { call ->
            val facts = call.getArgument<String>(1)
            check("customerId" !in facts && "name" !in facts && "shares" !in facts)
            check("contributionPp" in facts && "openingWeightPct" in facts)
            "검토용 모의 응답"
        }.thenThrow(IllegalStateException("offline"))
        check(simulatedLive.prepare(AiRequest(1,AiMode.DRAFT,month="2026-11")).run(null).source == "TIMELY")
        check(simulatedLive.prepare(AiRequest(1,AiMode.DRAFT,month="2026-11")).run(null).source == "FALLBACK")
        action("ai","""{"customerId":1,"month":"2026-11","mode":"CHECK","memo":"a@example.org"}""")
            .andExpect { status { isUnprocessableEntity() } }
        action("review","""{"customerId":1,"easy":"쉽게","expert":"전문가"}""")
            .andExpect { status { isOk() } }
        action("review","""{"customerId":1,"note":"  메모  "}""").andExpect {
            status { isOk() }
            jsonPath("$.status") { value("DRAFT") }
            jsonPath("$.note") { value("메모") }
        }
        action("review","""{"customerId":1,"note":"${"a".repeat(501)}"}""")
            .andExpect { status { isUnprocessableEntity() } }
        mvc.get("/api/admin/history?month=2026-11"){ header("X-Report-Key",admin) }.andExpect {
            jsonPath("$.events[0].event") { value("EDIT") }
            jsonPath("$.runs[0].status") { value("SUCCESS") }
            jsonPath("$.prices[0].symbol") { value("BND") }
        }
        mvc.post("/api/admin/collect"){ header("X-Report-Key",alice) }.andExpect { status { isForbidden() } }
        mvc.get("/api/me/reports"){ header("X-Report-Key",admin) }.andExpect { status { isForbidden() } }
        db.update("UPDATE monthly_holdings SET shares=shares+1 WHERE customer_id=1")
        action("review",approve,"approver-test-xx").andExpect { status { isConflict() } }
        market.store(snapshot)
        mine().andExpect{jsonPath("$.length()"){value(0)}}
        action("review",approve,admin).andExpect{status{isForbidden()}}
        action("review",approve,"writer-test-xxxx").andExpect{status{isForbidden()}}
        action("generate",generate,"approver-test-xx").andExpect{status{isForbidden()}}
        action("review",approve,alice).andExpect{status{isForbidden()}}
        db.update("INSERT INTO collection_runs(source,status) VALUES ('test','INVALID_DATA')")
        action("review",approve,"approver-test-xx").andExpect{status{isConflict()}}
        action("generate",generate).andExpect{status{isConflict()}}
        market.store(snapshot)
        action("review",approve.replace("메모","변조"),"approver-test-xx").andExpect{status{isConflict()}}
        action("review",approve,"approver-test-xx").andExpect{status{isOk()}}
        action("review",approve,"approver-test-xx").andExpect { status { isConflict() } }
        mine("/1").andExpect { jsonPath("$[0].status") { value("APPROVED") } }
        mine().andExpect { jsonPath("$[0].easy") { value("쉽게") }; jsonPath("$[0].expert") { value("전문가") } }
        mine().andExpect{jsonPath("$.length()"){value(1)};jsonPath("$[0].note"){value("메모")}}
        mine("/2").andExpect{status{isForbidden()}}
        action("generate",generate).andExpect{status{isConflict()}}
    }
}
