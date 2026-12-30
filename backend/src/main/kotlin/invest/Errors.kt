package invest

import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.ResponseStatus

@ResponseStatus(HttpStatus.UNAUTHORIZED)
class InvalidKey : RuntimeException()

@ResponseStatus(HttpStatus.FORBIDDEN)
class AccessDenied : RuntimeException()

@ResponseStatus(HttpStatus.CONFLICT)
class ReportConflict : RuntimeException()

@ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
class CollectionFailed(problem: String) : RuntimeException(problem)
