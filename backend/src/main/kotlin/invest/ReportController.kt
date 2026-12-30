package invest

import org.springframework.web.bind.annotation.*
import org.springframework.web.server.ResponseStatusException
import org.springframework.http.HttpStatus.*

import io.swagger.v3.oas.annotations.*
import io.swagger.v3.oas.annotations.media.*
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.security.*
import io.swagger.v3.oas.annotations.enums.*
import io.swagger.v3.oas.annotations.info.Info
import io.swagger.v3.oas.annotations.tags.Tag

data class Health(@field:Schema(example="UP") val status:String)
data class Generate(@field:Schema(example="2") val customerId:Int)
data class Review(
    @field:Schema(example="2") val customerId:Int,
    @field:Schema(requiredMode=Schema.RequiredMode.NOT_REQUIRED, maxLength=500, example="검토 중") val note:String="",
    @field:Schema(defaultValue="false") val approve:Boolean=false,
    val easy: String? = null, val expert: String? = null
)
data class ApiError(val error:String, val status:Int?, val timestamp:String?, val path:String?)

@OpenAPIDefinition(
    info = Info(title="InvestReport · 투자보고서 API", version="1.0.0", description="""선택한 월의 모의 계좌의 월간 보고서입니다. 가격과 평가액(start, end)은 USD 기준입니다. portfolioPct와 benchmarkPct는 수익률(%), excessPp는 두 수익률의 차이(%p)입니다.

**첫 실습**  GET /api/health → Try it out → Execute를 누르면 정상 서버는 200과 UP을 반환합니다.

**인증**  Authorize에 직원 또는 고객의 접속 코드만 입력하세요. 역할을 바꿀 때는 Logout 후 새 코드를 입력하세요.
실행 결과의 curl 예시에는 코드가 보일 수 있으니 공유하지 마세요.

**주의**  GET은 조회입니다. POST는 연결된 DB를 변경합니다. 수집 → 초안 생성 → 검토 및 승인 → 고객 조회 순서로 진행합니다.
"""),
    tags = [Tag(name="시작"), Tag(name="직원 조회"), Tag(name="직원 작업"), Tag(name="고객 조회")]
)
@SecurityScheme(name="ReportKey", type=SecuritySchemeType.APIKEY, `in`=SecuritySchemeIn.HEADER,
    paramName="X-Report-Key", description="직원은 관리자 코드, 고객은 본인 코드를 사용합니다.")
@RestController
@RequestMapping(value=["/api"], produces=["application/json"])
class ReportController(
    private val service: ReportService,
    private val access: AccessService,
    private val market: MarketService
) {
    @ApiResponse(responseCode="200", description="성공", useReturnTypeSchema=true)
    @Operation(tags=["시작"], summary="서버 상태 확인",
        description="서버가 응답하는지 확인합니다. 데이터베이스 연결은 검사하지 않습니다.")
    @GetMapping("/health")
    fun health() = Health("UP")

    @ApiResponse(responseCode="200", description="성공", useReturnTypeSchema=true)
    @Operation(tags=["직원 조회"], summary="고객 및 보유 종목 조회", security=[SecurityRequirement(name="ReportKey")],
        description="고객 번호순으로 정렬합니다.")
    @ApiResponse(responseCode="401", description="접속 코드 누락 또는 불일치", content=[Content(schema=Schema(implementation=ApiError::class))])
    @ApiResponse(responseCode="403", description="역할 또는 고객 번호 불일치", content=[Content(schema=Schema(implementation=ApiError::class))])
    @ApiResponse(responseCode="422", description="수집 실패, 잘못된 가격 또는 계산 입력, 메모 길이 초과", content=[Content(schema=Schema(implementation=ApiError::class))])
    @GetMapping("/admin/customers")
    fun customers(@RequestParam("month",required=false) month:String?, @Parameter(hidden=true) @RequestHeader("X-Report-Key") key:String?):List<Customer> {
        access.staff(key,"ADMIN","WRITER","APPROVER")
        return service.customers(selected(month))
    }

    @ApiResponse(responseCode="200", description="성공", useReturnTypeSchema=true)
    @Operation(tags=["직원 조회"], summary="전체 보고서 조회", security=[SecurityRequirement(name="ReportKey")],
        description="초안과 승인본을 월 내림차순, 고객 번호순으로 반환합니다.")
    @ApiResponse(responseCode="401", description="접속 코드 누락 또는 불일치", content=[Content(schema=Schema(implementation=ApiError::class))])
    @ApiResponse(responseCode="403", description="역할 또는 고객 번호 불일치", content=[Content(schema=Schema(implementation=ApiError::class))])
    @GetMapping("/admin/reports")
    fun reports(@RequestParam("month",required=false) month:String?, @Parameter(hidden=true) @RequestHeader("X-Report-Key") key:String?):List<Report> {
        access.staff(key,"ADMIN","WRITER","APPROVER")
        val m = selected(month)
        return service.list().filter { it.month == m }
    }

    @ApiResponse(responseCode="200", description="성공", useReturnTypeSchema=true)
    @Operation(tags=["직원 조회"], summary="수집 및 검토 이력 조회", security=[SecurityRequirement(name="ReportKey")],
        description="최근 수집 8건, 작업 10건 및 저장된 가격을 반환합니다.")
    @ApiResponse(responseCode="401", description="접속 코드 누락 또는 불일치", content=[Content(schema=Schema(implementation=ApiError::class))])
    @ApiResponse(responseCode="403", description="역할 또는 고객 번호 불일치", content=[Content(schema=Schema(implementation=ApiError::class))])
    @GetMapping("/admin/history")
    fun history(@RequestParam("month",required=false) month:String?, @Parameter(hidden=true) @RequestHeader("X-Report-Key") key:String?):History {
        val role=access.staff(key,"ADMIN","WRITER","APPROVER")
        val h=service.history(selected(month))
        return if(role=="ADMIN")h else h.copy(events=emptyList())
    }

    @ApiResponse(responseCode="200", description="성공", useReturnTypeSchema=true)
    @Operation(tags=["직원 작업"], summary="시세와 모의 계좌 수집", security=[SecurityRequirement(name="ReportKey")],
        description="성공 시 보유 내역을 교체하고 가격을 갱신합니다. 실패도 기록되며 다음 수집 성공 전까지 생성과 승인이 차단됩니다.")
    @ApiResponse(responseCode="400", description="잘못된 JSON 또는 매개변수 형식", content=[Content(schema=Schema(implementation=ApiError::class))])
    @ApiResponse(responseCode="401", description="접속 코드 누락 또는 불일치", content=[Content(schema=Schema(implementation=ApiError::class))])
    @ApiResponse(responseCode="403", description="역할 또는 고객 번호 불일치", content=[Content(schema=Schema(implementation=ApiError::class))])
    @ApiResponse(responseCode="422", description="수집 실패, 잘못된 가격 또는 계산 입력, 메모 길이 초과", content=[Content(schema=Schema(implementation=ApiError::class))])
    @PostMapping("/admin/collect")
    fun collect(@RequestParam("month",required=false) month:String?, @Parameter(hidden=true) @RequestHeader("X-Report-Key") key:String?):Snapshot {
        access.staff(key,"ADMIN","WRITER")
        return market.collect(selected(month))
    }

    @ApiResponse(responseCode="200", description="성공", useReturnTypeSchema=true)
    @Operation(tags=["직원 작업"], summary="보고서 초안 생성", security=[SecurityRequirement(name="ReportKey")],
        description="재생성하면 기존 초안과 메모를 덮어씁니다. 승인된 보고서는 보호됩니다.")
    @ApiResponse(responseCode="400", description="잘못된 JSON 또는 매개변수 형식", content=[Content(schema=Schema(implementation=ApiError::class))])
    @ApiResponse(responseCode="401", description="접속 코드 누락 또는 불일치", content=[Content(schema=Schema(implementation=ApiError::class))])
    @ApiResponse(responseCode="403", description="역할 또는 고객 번호 불일치", content=[Content(schema=Schema(implementation=ApiError::class))])
    @ApiResponse(responseCode="404", description="생성 대상 고객 없음", content=[Content(schema=Schema(implementation=ApiError::class))])
    @ApiResponse(responseCode="409", description="최근 수집 실패 또는 미수집, 이미 승인됨, 검토할 초안 없음 또는 승인 시 보유 내역 변경", content=[Content(schema=Schema(implementation=ApiError::class))])
    @ApiResponse(responseCode="415", description="요청 본문은 application/json 형식이어야 합니다.", content=[Content(schema=Schema(implementation=ApiError::class))])
    @ApiResponse(responseCode="422", description="수집 실패, 잘못된 가격 또는 계산 입력, 메모 길이 초과", content=[Content(schema=Schema(implementation=ApiError::class))])
    @PostMapping("/admin/reports/generate")
    fun generate(@RequestParam("month",required=false) month:String?, @Parameter(hidden=true) @RequestHeader("X-Report-Key") key:String?,@RequestBody request:Generate):Report {
        access.staff(key,"ADMIN","WRITER")
        return service.generate(selected(month),request.customerId) ?: throw ResponseStatusException(NOT_FOUND)
    }

    @ApiResponse(responseCode="200", description="성공", useReturnTypeSchema=true)
    @Operation(tags=["직원 작업"], summary="메모 저장 또는 최종 승인", security=[SecurityRequirement(name="ReportKey")],
        description="approve가 false이면 초안으로 저장합니다. note를 생략하면 메모가 지워집니다. true이면 승인 담당자만 저장된 초안을 그대로 공개할 수 있습니다. 승인 취소 API는 없습니다.")
    @ApiResponse(responseCode="400", description="잘못된 JSON 또는 매개변수 형식", content=[Content(schema=Schema(implementation=ApiError::class))])
    @ApiResponse(responseCode="401", description="접속 코드 누락 또는 불일치", content=[Content(schema=Schema(implementation=ApiError::class))])
    @ApiResponse(responseCode="403", description="역할 또는 고객 번호 불일치", content=[Content(schema=Schema(implementation=ApiError::class))])
    @ApiResponse(responseCode="409", description="최근 수집 실패 또는 미수집, 이미 승인됨, 검토할 초안 없음 또는 승인 시 보유 내역 변경", content=[Content(schema=Schema(implementation=ApiError::class))])
    @ApiResponse(responseCode="415", description="요청 본문은 application/json 형식이어야 합니다.", content=[Content(schema=Schema(implementation=ApiError::class))])
    @ApiResponse(responseCode="422", description="수집 실패, 잘못된 가격 또는 계산 입력, 메모 길이 초과", content=[Content(schema=Schema(implementation=ApiError::class))])
    @PostMapping("/admin/reports/review")
    fun review(@RequestParam("month",required=false) month:String?, @Parameter(hidden=true) @RequestHeader("X-Report-Key") key:String?,@RequestBody request:Review):Report {
        if(request.approve)access.staff(key,"APPROVER") else access.staff(key,"ADMIN","WRITER")
        return service.review(selected(month),request.customerId, request.note, request.approve, request.easy, request.expert)
    }

    @ApiResponse(responseCode="200", description="성공", useReturnTypeSchema=true)
    @Operation(tags=["고객 조회"], summary="내 승인 보고서 조회", security=[SecurityRequirement(name="ReportKey")],
        description="접속 코드로 본인을 식별합니다. 승인본이 없으면 빈 배열을 반환합니다.")
    @ApiResponse(responseCode="401", description="접속 코드 누락 또는 불일치", content=[Content(schema=Schema(implementation=ApiError::class))])
    @ApiResponse(responseCode="403", description="역할 또는 고객 번호 불일치", content=[Content(schema=Schema(implementation=ApiError::class))])
    @GetMapping("/me/reports")
    fun mine(@Parameter(hidden=true) @RequestHeader("X-Report-Key") key:String?) = ownReports(key,null)

    @ApiResponse(responseCode="200", description="성공", useReturnTypeSchema=true)
    @Operation(tags=["고객 조회"], summary="고객 번호로 본인 보고서 조회", security=[SecurityRequirement(name="ReportKey")],
        description="본인의 번호만 허용합니다. 직원 코드와 다른 고객의 번호는 403을 반환합니다.")
    @ApiResponse(responseCode="400", description="잘못된 JSON 또는 매개변수 형식", content=[Content(schema=Schema(implementation=ApiError::class))])
    @ApiResponse(responseCode="401", description="접속 코드 누락 또는 불일치", content=[Content(schema=Schema(implementation=ApiError::class))])
    @ApiResponse(responseCode="403", description="역할 또는 고객 번호 불일치", content=[Content(schema=Schema(implementation=ApiError::class))])
    @GetMapping("/me/reports/{customer}")
    fun mineById(@Parameter(hidden=true) @RequestHeader("X-Report-Key") key:String?,@PathVariable("customer") customer:Int) =
        ownReports(key,customer)

    private fun selected(month:String?) = period(month ?: currentMonth()).toString()

    private fun ownReports(key: String?, customer: Int?): List<Report> =
        service.approvedFor(access.customer(key, customer))

    @ExceptionHandler(IllegalArgumentException::class)
    @ResponseStatus(UNPROCESSABLE_ENTITY)
    fun invalid()=mapOf("error" to "입력값을 확인하세요.")
}
