package invest

import java.security.MessageDigest
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service

@Service
class AccessService(@Value("\${REPORT_KEYS}") keys:String,
    @Value("\${OPS_WRITER:}") writer:String,
    @Value("\${OPS_APPROVER:}") approver:String,
    @Value("\${OPS_SCHEDULER:}") scheduler:String) {
    // Independent random demo keys, ordered admin, A, B, C, D, E. ID 4 belongs to the administrator. Never sent in URLs.
    private val codes=keys.split(",").also { require(it.size in listOf(4,6) && it.distinct().size==it.size && it.all{v->v.length>=16}) }
    private val extras=listOf(writer,approver,scheduler)
    init {
        val all=codes+extras.filter{it.isNotBlank()}
        require(all.distinct().size==all.size && all.all{it.length>=16})
    }
    fun role(key:String?):String {
        val i=extras.indexOfFirst{it.isNotBlank() && MessageDigest.isEqual(it.toByteArray(),key.orEmpty().toByteArray())}
        if(i>=0)return listOf("WRITER","APPROVER","SCHEDULER")[i]
        return if(identity(key)==0)"ADMIN" else "CUSTOMER"
    }
    fun staff(key:String?,vararg roles:String):String = role(key).also { if(it !in roles)throw AccessDenied() }
    private fun identity(key:String?):Int {
        val id=codes.indexOfFirst{ MessageDigest.isEqual(it.toByteArray(),key.orEmpty().toByteArray()) }
        if(id<0) throw InvalidKey()
        return listOf(0,1,2,3,5,6)[id]
    }
    fun admin(key:String?){
        if(role(key)!="ADMIN") throw AccessDenied()
    }

    fun customer(key: String?, requestedId: Int?): Int {
        if(role(key)!="CUSTOMER") throw AccessDenied()
        val id = identity(key)
        if (id == 0 || (requestedId != null && requestedId != id)) throw AccessDenied()
        return id
    }
}
