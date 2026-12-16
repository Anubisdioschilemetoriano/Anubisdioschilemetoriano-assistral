package org.anubisblack.core

import org.anubisblack.core.audit.AuditSink

/** Sumidero de auditoría en memoria para inspeccionar qué registró cada capa. */
class RecordingAudit : AuditSink {
    data class Entry(val tag: String, val level: String, val message: String)

    private val _entries = java.util.Collections.synchronizedList(ArrayList<Entry>())
    val entries: List<Entry> get() = synchronized(_entries) { _entries.toList() }

    override fun log(tag: String, level: String, message: String, meta: Map<String, String>) {
        _entries.add(Entry(tag, level, message))
    }

    fun has(tag: String, level: String) = entries.any { it.tag == tag && it.level == level }
}
