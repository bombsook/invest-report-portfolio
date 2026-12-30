package invest

import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.stereotype.Component
import java.net.URI
import java.net.http.*
import java.time.Duration
import java.util.concurrent.Flow
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@Component
class TimelyClient(private val json: ObjectMapper) {
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).build()

    fun complete(instruction: String, facts: String, emit: (String) -> Unit): String? {
        val key = System.getenv("TIMELY_API_KEY")?.takeIf { it.isNotBlank() } ?: return null
        val payload = mapOf(
            "stream" to true,
            "model" to (System.getenv("TIMELY_MODEL")?.takeIf { it.isNotBlank() } ?: "gpt-5.5"),
            "max_completion_tokens" to 1500,
            "messages" to listOf(
                mapOf("role" to "system", "content" to instruction),
                mapOf("role" to "user", "content" to facts)
            )
        )
        val request = HttpRequest.newBuilder(URI.create("https://api.timelyrouter.ai/v1/chat/completions"))
            .timeout(Duration.ofSeconds(35))
            .header("Authorization", "Bearer " + key)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload))).build()
        val lines = TimelyLines(json, emit)
        val pending = client.sendAsync(request, HttpResponse.BodyHandlers.fromLineSubscriber(lines))
        try {
            val response = pending.get(35, TimeUnit.SECONDS)
            return if (response.statusCode() == 200) lines.result() else null
        } finally {
            pending.cancel(true)
            lines.cancel()
        }
    }
}

// The HTTP client assembles UTF-8 lines even when a Korean character spans packets.
internal class TimelyLines(private val json: ObjectMapper, private val emit: (String) -> Unit) : Flow.Subscriber<String> {
    private val subscription = AtomicReference<Flow.Subscription>()
    private val text = StringBuilder()
    private var stopped = false
    private var done = false
    private var failed = false
    override fun onSubscribe(s: Flow.Subscription) {
        subscription.set(s)
        s.request(1)
    }
    override fun onNext(line: String) {
        if (line.startsWith("data:") && !done) {
            val data = line.substringAfter(':').trim()
            if (data == "[DONE]") done = true
            else {
                val event = json.readTree(data)
                check(!event.has("error"))
                val choice = event.path("choices").path(0)
                val part = choice.path("delta").path("content").asText("")
                if (part.isNotEmpty()) {
                    check(!stopped && text.length + part.length <= 500)
                    text.append(part)
                    emit(part)
                }
                val reason = choice.path("finish_reason").asText("")
                if (reason.isNotEmpty()) {
                    check(reason == "stop")
                    stopped = true
                }
            }
        }
        subscription.get()?.request(1)
    }
    override fun onError(error: Throwable) { failed = true }
    override fun onComplete() {}
    fun cancel() { subscription.getAndSet(null)?.cancel() }
    fun result() = text.toString().trim().takeIf { !failed && done && stopped && it.isNotEmpty() }
}
