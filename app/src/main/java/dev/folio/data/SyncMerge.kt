package dev.folio.data

import java.io.File
import java.security.MessageDigest
import java.util.UUID

internal fun fingerprint(entry: Entry): String {
    val digest = MessageDigest.getInstance("SHA-256")
    digest.update(entry.copy(id=1,coverPath=null,drawingPath=null).toString().removeSuffix(", history=null)").let { if(entry.history==null) "$it)" else it }.replace(Regex(", finishedOn=null[)]$"), ")").toByteArray())
    for (path in listOf(entry.coverPath,entry.drawingPath)) {
        digest.update((path?.let { File(it).length() } ?: -1L).toString().toByteArray())
        if (path != null) File(path).inputStream().use { stream ->
            val buf = ByteArray(32768)
            while (true) {
                val n = stream.read(buf)
                if (n < 0) break
                digest.update(buf,0,n)
            }
        }
    }
    return java.util.Base64.getEncoder().encodeToString(digest.digest())
}

// An absent record is never a delete instruction. Keep both sides of a divergent edit.
internal fun reconcile(local: List<Entry>, remote: List<Entry>, base: Map<Long,String>): List<Entry> {
    val result = local.associateByTo(linkedMapOf()) { it.id }
    val reserved = remote.mapTo(hashSetOf()) { it.id }
    for (incoming in remote) {
        val here = result[incoming.id]
        if (here == null) {
            result[incoming.id] = incoming
            continue
        }
        val a = fingerprint(here)
        val b = fingerprint(incoming)
        when {
            a == b || b == base[incoming.id] -> Unit
            a == base[incoming.id] -> result[incoming.id] = incoming
            else -> {
                var id = UUID.nameUUIDFromBytes(("${incoming.id}:$b").toByteArray()).mostSignificantBits and Long.MAX_VALUE
                while (id == 0L || id in reserved || id in result) {
                    if (result[id]?.let(::fingerprint) == b) break
                    id = (id+1) and Long.MAX_VALUE
                }
                result.putIfAbsent(id, incoming.copy(id=id))
            }
        }
    }
    return result.values.toList()
}
