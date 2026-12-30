package invest

import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.Test

class TimelyLinesTest {
    @Test fun onlyCompleteStreamsProduceResults() {
        val parts = mutableListOf<String>()
        val stream = TimelyLines(ObjectMapper()) { parts.add(it) }
        stream.onNext(": ping")
        stream.onNext("""data: {"choices":[{"delta":{"content":"월간 "},"finish_reason":null}]}""")
        stream.onNext("""data: {"choices":[{"delta":{"content":"수익률"}}]}""")
        check(parts == listOf("월간 ", "수익률"))
        check(stream.result() == null)
        stream.onNext("""data: {"choices":[{"delta":{},"finish_reason":"stop"}]}""")
        check(stream.result() == null)
        stream.onNext("data: [DONE]")
        check(stream.result() == "월간 수익률")
    }
}
