package id.distrosaja.pos

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Attendance logic. Pure Kotlin — no Android dependencies, covered by
 * manual-build/tests/LogicTests.kt.
 *
 * Odoo stores datetimes in UTC ("yyyy-MM-dd HH:mm:ss", naive). The
 * device shows times in WIB (Asia/Jakarta, UTC+7) and writes "now" in
 * UTC. All conversions go through here so the UI never guesses.
 *
 * Models (standard Odoo, hr_attendance installed 6 Dec 2026):
 * - hr.employee: name, attendance_state (checked_in / checked_out),
 *   job_title, company_id, active.
 * - hr.attendance: employee_id, check_in, check_out, worked_hours,
 *   date. One record per check-in; check_out stays empty until the
 *   employee checks out.
 */

/** One employee with today's attendance state, for the list. */
data class EmployeeAttendance(
    val id: Long,
    val name: String,
    val jobTitle: String,
    /** Raw attendance_state from hr.employee ("checked_in"/"checked_out"). */
    val state: String,
    /** Today's open hr.attendance record id, or -1 when checked out. */
    val openRecordId: Long = -1,
    /** Today's check-in time (Odoo UTC string), empty when not checked in. */
    val todayCheckIn: String = "",
    /** Today's check-out time (Odoo UTC string), empty when not checked out yet. */
    val todayCheckOut: String = ""
) {
    val isCheckedIn: Boolean get() = openRecordId > 0
}

object Attendance {

    private val UTC: TimeZone get() = TimeZone.getTimeZone("UTC")
    private val WIB: TimeZone get() = TimeZone.getTimeZone("Asia/Jakarta")

    private fun utcFormat(): SimpleDateFormat =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { timeZone = UTC }

    private fun wibFormat(): SimpleDateFormat =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { timeZone = WIB }

    /** "now" formatted the way Odoo expects a datetime (UTC, naive). */
    fun nowUtcString(now: Date = Date()): String = utcFormat().format(now)

    /** Odoo UTC datetime string -> display string in WIB, or "" for empty/false. */
    fun formatWib(odooUtc: String?): String {
        if (odooUtc.isNullOrBlank() || odooUtc == "false") return ""
        return try {
            val date = utcFormat().parse(odooUtc) ?: return odooUtc
            wibFormat().format(date)
        } catch (_: Exception) {
            odooUtc
        }
    }

    /**
     * Odoo UTC datetime string -> "dd/MM/yyyy HH:mm" in WIB, the
     * date format the Odoo receipt design's Order Info block shows
     * (e.g. "06/12/2026 18:58"). "" for empty/false/unparseable.
     */
    fun formatWibShort(odooUtc: String?): String {
        if (odooUtc.isNullOrBlank() || odooUtc == "false") return ""
        return try {
            val date = utcFormat().parse(odooUtc) ?: return ""
            SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).apply { timeZone = WIB }.format(date)
        } catch (_: Exception) {
            ""
        }
    }

    /** Odoo UTC datetime string -> epoch millis, or -1 when unparseable. */
    fun parseUtcMillis(odooUtc: String?): Long {
        if (odooUtc.isNullOrBlank() || odooUtc == "false") return -1
        return try {
            utcFormat().parse(odooUtc)?.time ?: -1
        } catch (_: Exception) {
            -1
        }
    }

    /**
     * Start of "today" in WIB, expressed as an Odoo UTC datetime
     * string — used as the lower bound when searching today's records.
     * E.g. 2026-12-06 00:00 WIB = 2026-12-05 17:00 UTC.
     */
    fun todayStartUtcString(now: Date = Date()): String {
        val cal = Calendar.getInstance(WIB, Locale.US)
        cal.time = now
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return utcFormat().format(cal.time)
    }

    /** "Hari ini" label in WIB, e.g. "6 Des 2026". */
    fun todayLabelWib(now: Date = Date()): String {
        val fmt = SimpleDateFormat("d MMM yyyy", Locale("id", "ID")).apply { timeZone = WIB }
        return fmt.format(now)
    }

    /**
     * Builds one [EmployeeAttendance] from an hr.employee row plus
     * that employee's attendance rows of today (already filtered by
     * the caller to check_in >= today start). The open record is the
     * one with an empty check_out; the latest closed one (if any)
     * supplies today's check-out time.
     *
     * [attendanceState] is the raw hr.employee attendance_state.
     * [rows] are triples of (record id, check_in UTC, check_out UTC).
     */
    fun buildEmployee(
        employeeId: Long,
        name: String,
        jobTitle: String,
        attendanceState: String,
        rows: List<Triple<Long, String, String>>
    ): EmployeeAttendance {
        var openId = -1L
        var checkIn = ""
        var checkOut = ""
        var latestClosedOut = ""
        var latestClosedOutMillis = -1L
        for ((id, inStr, outStr) in rows) {
            if (outStr.isBlank() || outStr == "false") {
                openId = id
                checkIn = inStr
            } else {
                val millis = parseUtcMillis(outStr)
                if (millis > latestClosedOutMillis) {
                    latestClosedOutMillis = millis
                    latestClosedOut = outStr
                    // Keep the check-in of the latest closed record too.
                    if (checkIn.isEmpty()) checkIn = inStr
                }
            }
        }
        if (openId < 0) checkOut = latestClosedOut
        // Trust the open record over the stored state: if a record is
        // open the employee is checked in, whatever attendance_state
        // says (it can lag after a write from another device).
        val state = if (openId > 0) "checked_in" else attendanceState
        return EmployeeAttendance(
            id = employeeId,
            name = name,
            jobTitle = jobTitle,
            state = state,
            openRecordId = openId,
            todayCheckIn = checkIn,
            todayCheckOut = checkOut
        )
    }

    /** Worked time so far today, in whole minutes (check-in -> now, or check-in -> check-out). */
    fun workedMinutes(employee: EmployeeAttendance, now: Date = Date()): Long {
        val inMillis = parseUtcMillis(employee.todayCheckIn)
        if (inMillis < 0) return 0
        val endMillis = if (employee.todayCheckOut.isNotEmpty()) {
            parseUtcMillis(employee.todayCheckOut)
        } else {
            now.time
        }
        if (endMillis < inMillis) return 0
        return (endMillis - inMillis) / 60_000
    }

    /** "2j 15m" style duration for display. */
    fun formatDuration(minutes: Long): String {
        if (minutes <= 0) return "0m"
        val hours = minutes / 60
        val mins = minutes % 60
        return if (hours > 0) "${hours}j ${mins}m" else "${mins}m"
    }
}
