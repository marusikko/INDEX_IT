package dev.folio.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import java.time.LocalDate

@Serializable
internal data class RepeatNote(val id:String,val date:String,val text:String="")
internal fun decodeNotes(raw:String?):List<RepeatNote> {
    if (raw==null) return emptyList()
    val notes=Json.decodeFromString<List<RepeatNote>>(raw)
    require(notes.distinctBy { it.id }.size==notes.size)
    notes.forEach { require(it.text.length<=20000 && it.date.length==10 && LocalDate.parse(it.date).year in 1..9999) }
    return notes.sortedBy { it.date }
}
internal fun encodeNotes(notes:List<RepeatNote>) = Json.encodeToString(notes.sortedBy { it.date })
