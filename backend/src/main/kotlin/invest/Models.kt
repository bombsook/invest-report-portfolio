package invest

import invest.PortfolioCalculator.Holding
import java.math.BigDecimal

data class History(val runs:List<Run>, val events:List<Event>, val prices:List<Price>,val collectedAt:java.time.Instant?)
data class Run(val source:String, val status:String, val created_at:java.time.Instant?)
data class Event(val event:String, val customer_id:Int?, val created_at:java.time.Instant?)
data class Price(val symbol:String, val price_date:java.time.LocalDate, val price:java.math.BigDecimal, val source:String)

data class Quote(val symbol:String,val day:String,val price:BigDecimal)
data class Snapshot(val quotes:List<Quote>,val positions:Map<Int,Map<String,Int>>, val details:Map<String,String> = emptyMap())

data class Customer(val id: Int, val name: String, val holdings: List<Holding>, val profile: Profile? = null)
data class Report(val customerId: Int, val name: String, val month: String,
                  val performance: PortfolioCalculator.Result, val summary: String,
                  val holdings: List<Holding> = emptyList(), val note: String = "",
                  @field:io.swagger.v3.oas.annotations.media.Schema(allowableValues=["DRAFT","APPROVED"])
                  val status: String = "DRAFT", val simulated: Boolean = true,
                  val easy: String = "", val expert: String = "", val asOf: String? = null, val profile: Profile? = null)
