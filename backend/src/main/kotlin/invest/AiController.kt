package invest

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import jakarta.annotation.PreDestroy
import jakarta.servlet.http.HttpServletResponse
import org.springframework.web.bind.annotation.*
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.util.concurrent.*

@RestController
@RequestMapping("/api/admin/reports/ai")
class AiController(private val access: AccessService, private val service: AiService) {
    private val workers = Executors.newVirtualThreadPerTaskExecutor()
    private val timer = Executors.newSingleThreadScheduledExecutor()

    @PreDestroy
    fun stop() {
        timer.shutdownNow()
        workers.shutdownNow()
    }

    @Operation(tags=["직원 작업"], summary="보고서 제안 · 완성된 JSON 응답",
        security=[SecurityRequirement(name="ReportKey")])
    @PostMapping(produces=["application/json"])
    fun suggest(@Parameter(hidden=true) @RequestHeader("X-Report-Key") key: String?,
                @RequestBody request: AiRequest): CompletableFuture<Suggestion> {
        access.staff(key,"ADMIN","WRITER")
        val job = service.prepare(request)
        return CompletableFuture.supplyAsync({ job.run(null) }, workers)
    }

    @Operation(tags=["직원 작업"], summary="초안·검수·쉬운 설명·전문가 설명 실시간 생성",
        description="delta는 미리보기, done은 최종 제안입니다. failed 또는 연결 종료 시 미완성 문장을 버립니다.",
        security=[SecurityRequirement(name="ReportKey")])
    @PostMapping("/stream", produces=["text/event-stream"])
    fun stream(@Parameter(hidden=true) @RequestHeader("X-Report-Key") key: String?,
               @RequestBody request: AiRequest, response: HttpServletResponse): SseEmitter {
        access.staff(key,"ADMIN","WRITER")
        val job = service.prepare(request)
        response.setHeader("Cache-Control", "no-store, no-transform")
        response.setHeader("X-Accel-Buffering", "no")
        val out = SseEmitter(45_000L)
        val task = FutureTask<Unit> {
            try {
                out.send(SseEmitter.event().name("start").data(mapOf("mode" to request.mode)))
                val result = job.run { part ->
                    out.send(SseEmitter.event().name("delta").data(mapOf("text" to part)))
                }
                out.send(SseEmitter.event().name("done").data(result))
                out.complete()
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            } catch (e: Exception) {
                val message = if (e is ResponseStatusException && e.statusCode.value() == 429)
                    "다른 요청을 처리하고 있습니다. 잠시 후 다시 시도하세요."
                else "생성이 중단되었습니다. 다시 시도하세요."
                runCatching { out.send(SseEmitter.event().name("failed").data(mapOf("message" to message))) }
                out.complete()
            }
        }
        // A periodic comment detects closed browsers even while the provider is silent.
        val pulse = timer.scheduleAtFixedRate({
            if (!task.isDone) workers.execute {
                try { out.send(SseEmitter.event().comment("ping")) }
                catch (_: Exception) { task.cancel(true) }
            }
        }, 3, 3, TimeUnit.SECONDS)
        fun cancel() {
            pulse.cancel(false)
            task.cancel(true)
        }
        out.onCompletion { cancel() }
        out.onTimeout { cancel() }
        out.onError { cancel() }
        workers.execute(task)
        return out
    }
}
