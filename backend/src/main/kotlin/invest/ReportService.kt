package invest

import org.springframework.transaction.annotation.Transactional
import org.springframework.stereotype.Service
import java.util.Locale

@Service
open class ReportService(
    private val ops:Ops, private val repository: ReportRepository,
    private val historyRepository: HistoryRepository,
    private val marketRepository: MarketRepository
) {

    open fun history(month:String) = historyRepository.recent(month)
    open fun approvedFor(id: Int) = repository.approvedFor(id)

    private fun requireReady(month:String) {
        if (!marketRepository.matches(month) || marketRepository.latestStatus(month) != "SUCCESS") throw ReportConflict()
    }

    @Transactional
    open fun review(month:String,id: Int, note: String, approve: Boolean, easy: String?, expert: String?): Report {
        require(listOfNotNull(easy, expert).all { it.length <= 500 })
        require(note.length <= 500)
        val draft = repository.lockDraft(id, month) ?: throw ReportConflict()
        if (approve) {
            requireReady(month)
            val current = repository.customers(month,id).singleOrNull() ?: throw ReportConflict()
            if (current.holdings != draft.holdings || (draft.asOf != null && draft.asOf != repository.closing(month))) throw ReportConflict()
        }
        if(approve && (note.trim()!=draft.note ||
            (easy!=null && easy.trim()!=draft.easy.orEmpty()) || (expert!=null && expert.trim()!=draft.expert.orEmpty()))) throw ReportConflict()
        val saved = draft.copy(note = note.trim(), status = if (approve) "APPROVED" else "DRAFT",
            easy = easy?.trim() ?: draft.easy, expert = expert?.trim() ?: draft.expert)
        repository.update(saved)
        ops.log(if(approve)"APPROVE" else "EDIT","$month / #$id",if(approve)draft.status else "메모 ${draft.note.length}자 / 설명 ${draft.easy.length+draft.expert.length}자",
            if(approve)saved.status else "메모 ${saved.note.length}자 / 설명 ${saved.easy.length+saved.expert.length}자")
        repository.audit(if (approve) "APPROVE" else "EDIT", id,month)
        return saved
    }

    open fun customers(month:String) = repository.customers(month)

    open fun list() = repository.list()

    @Transactional
    open fun generate(month:String,id: Int): Report? {
        requireReady(month)
        val customer = repository.customers(month,id).singleOrNull() ?: return null
        val report = compose(customer,month,repository.closing(month) ?: throw ReportConflict())
        if (!repository.save(report)) throw ReportConflict()
        ops.log("GENERATE","$month / #$id",null,"DRAFT")
        repository.audit("GENERATE", id,month)
        return report
    }

    open fun compose(customer: Customer,month:String,asOf:String): Report {
        val result = PortfolioCalculator.calculate(customer.holdings, "SPY")
        val diff = result.excessPp()
        val comparison = when (diff.signum()) {
            1 -> "SPY를 ${diff.abs()}%p 상회했습니다."
            -1 -> "SPY를 ${diff.abs()}%p 하회했습니다."
            else -> "SPY와 같은 수익률을 기록했습니다."
        }
        val amount = String.format(Locale.US, "%,.2f", result.end())
        val summary = "$asOf 기준 평가금액은 ${amount}달러입니다. 월간 가격수익률은 ${result.portfolioPct()}%이고, " +
            "벤치마크인 SPY의 수익률은 ${result.benchmarkPct()}%입니다. 포트폴리오는 $comparison"
        return Report(customer.id, customer.name, month, result, summary, customer.holdings, asOf=asOf,profile=customer.profile)
    }
}
