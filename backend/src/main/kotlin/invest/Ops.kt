package invest

import java.time.*
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.*
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import org.springframework.context.annotation.*
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.web.filter.OncePerRequestFilter
import jakarta.servlet.*
import jakarta.servlet.http.*
import io.micrometer.core.instrument.MeterRegistry
import org.springframework.boot.actuate.health.HealthEndpoint

fun actor()=SecurityContextHolder.getContext().authentication?.name ?: "SYSTEM"

@Service
class Ops(val db:JdbcTemplate) {
    @Volatile var aiLast="미호출"
    private val listeners=CopyOnWriteArrayList<SseEmitter>()
    fun listen():SseEmitter {
        val stream=SseEmitter(240000L)
        listeners.add(stream)
        stream.onCompletion {listeners.remove(stream)}
        stream.onTimeout {listeners.remove(stream)}
        stream.onError {listeners.remove(stream)}
        stream.send("CONNECTED")
        return stream
    }
    fun log(action:String,target:String,before:String?,after:String?) {
        db.update("INSERT INTO ops_events(actor,action,target,before_state,after_state) VALUES (?,?,?,?,?)",
            actor(),action,target,before,after)
    }
    fun finish(month:String,source:String,status:String,details:Map<String,String>){
        val info=details.entries.joinToString(" · "){it.key+" "+it.value}
        log("COLLECT",month+" "+source,status,info)
        org.slf4j.LoggerFactory.getLogger(Ops::class.java).info("market_job {} {} {}",month,source,status)
        listeners.forEach { stream -> runCatching{stream.send("$month $source $status")}.onFailure{listeners.remove(stream)} }
    }
}

@Configuration(proxyBeanMethods=false)
class ApiSecurity {
    @Bean
    fun chain(http:HttpSecurity,access:AccessService,ops:Ops):org.springframework.security.web.SecurityFilterChain {
        // Header credentials only. No cookies, sessions or HTTP Basic authentication.
        http.csrf{it.disable()}.sessionManagement{it.sessionCreationPolicy(org.springframework.security.config.http.SessionCreationPolicy.STATELESS)}
        http.addFilterBefore(object:OncePerRequestFilter(){
            override fun doFilterInternal(req:HttpServletRequest,res:HttpServletResponse,chain:FilterChain){
                val path=req.requestURI
                if(!path.startsWith("/api/"))return chain.doFilter(req,res)
                val role=try{access.role(req.getHeader("X-Report-Key"))}catch(e:InvalidKey){null}
                if(role!=null)SecurityContextHolder.getContext().authentication=
                    UsernamePasswordAuthenticationToken(role,null,listOf(SimpleGrantedAuthority("ROLE_"+role)))
                try { chain.doFilter(req,res) } finally {
                    if(res.status==401 || res.status==403)ops.log("DENIED",req.method+" "+(req.getAttribute(org.springframework.web.servlet.HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE)?.toString() ?: "/api/"+path.split("/").getOrNull(2).takeIf{it in setOf("admin","me","ops")}.orEmpty()),null,res.status.toString())
                }
            }
        },AnonymousAuthenticationFilter::class.java)
        http.exceptionHandling { it.authenticationEntryPoint { _,r,_->r.status=401 } }
        http.authorizeHttpRequests {
            it.dispatcherTypeMatchers(DispatcherType.ASYNC,DispatcherType.ERROR).permitAll()
                .requestMatchers("/actuator/**").denyAll()
                .requestMatchers("/api/ops/run").hasRole("SCHEDULER")
                .requestMatchers("/api/ops/**","/api/admin/etfs").hasRole("ADMIN")
                .requestMatchers("/api/admin/**").hasAnyRole("ADMIN","WRITER","APPROVER")
                .requestMatchers("/api/me/**").hasRole("CUSTOMER")
                .anyRequest().permitAll()
        }
        return http.build()
    }
}

@io.swagger.v3.oas.annotations.security.SecurityRequirement(name="ReportKey")
@RestController
class OperationsController(private val ops:Ops,private val market:MarketService,private val metrics:MeterRegistry,
    private val health:HealthEndpoint,private val access:AccessService,private val env:org.springframework.core.env.Environment) {
    @GetMapping("/api/admin/role")
    fun role()=mapOf("role" to actor())
    @PostMapping("/api/ops/run")
    fun run(@RequestHeader("X-Report-Key") key:String):Map<String,String>{
        access.staff(key,"SCHEDULER")
        return mapOf("status" to market.scheduled(ZonedDateTime.now(newYork),"CLOUD"))
    }
    @GetMapping("/api/ops/stream",produces=["text/event-stream"])
    fun events()=ops.listen()
    @GetMapping("/api/ops/status")
    fun status():Map<String,Any?> {
        val timers=metrics.find("http.server.requests").timers()
        val count=timers.sumOf{it.count()}
        val now=ZonedDateTime.now(newYork)
        val next=generateSequence(now.toLocalDate()){it.plusDays(1)}.take(10)
            .filter{it.year in 2026..2028 && session(it)}.map{it.atTime(closeHour(it),30).atZone(newYork)}
            .firstOrNull{it>now}
        return mapOf("server" to health.health().status.code,"database" to ops.db.queryForObject("select 1",Int::class.java),
            "ai" to env.getProperty("TIMELY_MODE","mock"),"aiLast" to ops.aiLast,"requests" to count,
            "avgMs" to if(count>0)(timers.sumOf{it.totalTime(TimeUnit.MILLISECONDS)}/count).toLong() else null,
            "errors" to timers.filter{it.id.getTag("status")?.startsWith("5")==true}.sumOf{it.count()},
            "reports" to ops.db.queryForObject("select count(*) from reports",Long::class.java),
            "next" to next?.toInstant(),"localSchedule" to env.getProperty("market.schedule","true"),
            "runs" to ops.db.queryForList("select at_time,target,before_state,after_state from ops_events where action='COLLECT' order by id desc limit 5"))
    }
    @GetMapping("/api/ops/audit")
    fun audit(@RequestParam(defaultValue="") user:String,@RequestParam(defaultValue="") action:String,
              @RequestParam(defaultValue="") from:String,@RequestParam(defaultValue="") until:String)=
        ops.db.queryForList("""select * from ops_events where actor like ? and action like ?
            and (at_time at time zone 'Asia/Seoul')::date between ?::date and ?::date order by id desc limit 100""",
            user.ifBlank{"%"},action.ifBlank{"%"},from.ifBlank{"2000-01-01"},until.ifBlank{"9999-12-31"})
}
