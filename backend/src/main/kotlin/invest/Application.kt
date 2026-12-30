package invest

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@org.springframework.scheduling.annotation.EnableScheduling
@SpringBootApplication(proxyBeanMethods = false)
class Application

fun main(args: Array<String>) {
    runApplication<Application>(*args)
}
