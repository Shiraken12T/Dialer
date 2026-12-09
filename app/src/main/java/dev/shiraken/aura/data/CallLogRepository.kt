package dev.shiraken.aura.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CallLog
import androidx.core.content.ContextCompat
import dev.shiraken.aura.core.util.Format
import dev.shiraken.aura.core.util.PhoneFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class CallLogRepository(private val context: Context) {
    private val resolver = context.contentResolver

    private fun canRead() = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED
    private fun canWrite() = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALL_LOG) == PackageManager.PERMISSION_GRANTED

    fun observe(limit: Int = 600): Flow<List<CallEntry>> = if (DemoData.enabled) DemoData.callLog else
        resolver.changes(CallLog.Calls.CONTENT_URI)
            .map { if (canRead()) query(null, null, limit) else emptyList() }
            .flowOn(Dispatchers.IO)

    /** Calls with [number] since midnight. */
    suspend fun countToday(number: String): Int {
        if (number.isBlank()) return 0
        val midnight = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        return forNumbers(listOf(number)).count { it.date >= midnight }
    }

    suspend fun forNumbers(numbers: List<String>): List<CallEntry> = withContext(Dispatchers.IO) {
        if (DemoData.enabled) return@withContext DemoData.callLog.value.filter { e -> numbers.any { PhoneFormat.same(it, e.number) } }
        if (!canRead() || numbers.isEmpty()) return@withContext emptyList()
        // Provider can't match loosely, so fetch recent calls and filter by trailing digits.
        query(null, null, 1500).filter { e -> numbers.any { PhoneFormat.same(it, e.number) } }
    }

    private fun query(selection: String?, args: Array<String>?, limit: Int): List<CallEntry> {
        val out = ArrayList<CallEntry>()
        resolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(
                CallLog.Calls._ID, CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.CACHED_PHOTO_URI,
                CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION, CallLog.Calls.PHONE_ACCOUNT_ID,
            ),
            selection, args, "${CallLog.Calls.DATE} DESC",
        )?.use { c ->
            while (c.moveToNext() && out.size < limit) {
                val type = when (c.getInt(4)) {
                    CallLog.Calls.INCOMING_TYPE, CallLog.Calls.ANSWERED_EXTERNALLY_TYPE -> CallType.INCOMING
                    CallLog.Calls.OUTGOING_TYPE -> CallType.OUTGOING
                    CallLog.Calls.MISSED_TYPE -> CallType.MISSED
                    CallLog.Calls.REJECTED_TYPE -> CallType.REJECTED
                    CallLog.Calls.BLOCKED_TYPE -> CallType.BLOCKED
                    CallLog.Calls.VOICEMAIL_TYPE -> CallType.VOICEMAIL
                    else -> CallType.INCOMING
                }
                out += CallEntry(
                    id = c.getLong(0),
                    number = c.getString(1) ?: "",
                    name = c.getString(2)?.takeIf { it.isNotBlank() },
                    photoUri = c.getString(3),
                    type = type,
                    date = c.getLong(5),
                    duration = c.getLong(6),
                    accountId = c.getString(7),
                )
            }
        }
        return out
    }

    suspend fun delete(ids: List<Long>): Unit = withContext(Dispatchers.IO) {
        if (DemoData.enabled) { DemoData.deleteCalls(ids); return@withContext }
        if (!canWrite() || ids.isEmpty()) return@withContext
        ids.chunked(400).forEach { chunk ->
            resolver.delete(CallLog.Calls.CONTENT_URI, "${CallLog.Calls._ID} IN (${chunk.joinToString { "?" }})", chunk.map { it.toString() }.toTypedArray())
        }
    }

    suspend fun clearAll(): Unit = withContext(Dispatchers.IO) {
        if (DemoData.enabled) DemoData.clearCalls()
        else if (canWrite()) resolver.delete(CallLog.Calls.CONTENT_URI, null, null)
    }

    suspend fun markMissedRead(): Unit = withContext(Dispatchers.IO) {
        if (DemoData.enabled) return@withContext
        if (!canWrite()) return@withContext
        val values = android.content.ContentValues().apply {
            put(CallLog.Calls.NEW, 0)
            put(CallLog.Calls.IS_READ, 1)
        }
        runCatching {
            resolver.update(CallLog.Calls.CONTENT_URI, values, "${CallLog.Calls.TYPE} = ? AND ${CallLog.Calls.NEW} = 1", arrayOf(CallLog.Calls.MISSED_TYPE.toString()))
        }
    }

    companion object {
        /**
         * Collapses every call with the same person on the same day into one row, placed at their
         * latest call. [personOf] maps a number to a saved contact, so a contact's different
         * numbers group together; unknown numbers group by number.
         */
        fun group(entries: List<CallEntry>, enabled: Boolean, personOf: (String) -> String? = { null }): List<CallGroup> {
            if (!enabled) return entries.map { CallGroup("c${it.id}", it.number, it.name, it.photoUri, it, listOf(it)) }
            val byKey = LinkedHashMap<String, ArrayList<CallEntry>>()
            for (e in entries) {
                val who = personOf(e.number)
                    ?: PhoneFormat.normalize(e.number).takeLast(9).ifBlank { "private${e.id}" }
                byKey.getOrPut("${Format.dayKey(e.date)}|$who") { ArrayList() }.add(e)
            }
            return byKey.values.map { list ->
                val first = list.first()
                CallGroup("g${first.id}", first.number, list.firstNotNullOfOrNull { it.name }, list.firstNotNullOfOrNull { it.photoUri }, first, list)
            }
        }
    }
}
