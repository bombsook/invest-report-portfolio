package invest

import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.stereotype.Component
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.CompletableFuture

@Component
class MarketCollector(private val json: ObjectMapper) {
    private fun call(arg:String, arg2:String, input:ByteArray=byteArrayOf(),script:String="collector.py"):ByteArray {
        val process = ProcessBuilder("python", "../data-collector/$script",arg,arg2).apply {
            environment().keys.removeAll(setOf("DB_PASSWORD", "REPORT_KEYS", "OPS_WRITER", "OPS_APPROVER", "OPS_SCHEDULER", "TIMELY_API_KEY", "UPSTAGE_API_KEY"))
        }.redirectError(ProcessBuilder.Redirect.DISCARD).start()
        val output=CompletableFuture.supplyAsync { process.inputStream.use { it.readBytes() } }
        process.outputStream.use { it.write(input) }
        if (!process.waitFor(165, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            throw TimeoutException()
        }
        check(process.exitValue() == 0)
        return output.get(2,TimeUnit.SECONDS)
    }
    fun analyze(end:String,symbols:List<String>) =
        json.readTree(call(end,"monthly",json.writeValueAsBytes(symbols),"analytics.py"))

    fun lookup(symbol:String):String = try {
        String(call("--lookup",symbol)).trim().also { java.time.YearMonth.parse(it) }
    }catch(e:Exception){ throw IllegalArgumentException("USD ETF lookup failed",e) }

    fun fetch(month:String,items:List<Etf>,profiles:List<Profile>)=load(month,items,profiles,true)
    fun preview(month:String,items:List<Etf>,profiles:List<Profile>)=load(month,items,profiles,false)
    private fun load(month:String,items:List<Etf>,profiles:List<Profile>,retry:Boolean): Snapshot {
        val last = cutoff(period(month))
        require(last.toString().startsWith(month))
        if(last.year in 2026..2028)require(java.time.YearMonth.from(previousSession(last)).toString()==month)
        val input=json.writeValueAsBytes(mapOf("retry" to retry,"expected" to expectedDates(period(month),last), "assets" to items.associate { it.symbol to it.category }, "profiles" to profiles))
        val result=json.readTree(call(month,last.toString(),input))
        if(!result.has("quotes")) throw FailedSymbols(result.path("details").properties().associate { it.key to it.value.asText() })
        return json.treeToValue(result, Snapshot::class.java)
    }
}
