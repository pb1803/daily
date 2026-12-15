package com.daymind.privateapp

import java.util.UUID

data class Task(val id: String = UUID.randomUUID().toString(), val title: String,
    val duration: Int, val start: Int? = null, val fixed: Boolean = false,
    val priority: Int = 2, val done: Boolean = false) {
    val end: Int? get() = start?.plus(duration)
}
data class Preferences(val wake: Int = 420, val sleep: Int = 1380)
data class Plan(val tasks: List<Task>, val warnings: List<String>)

object Planner {
    fun validate(t: Task) {
        require(t.title.isNotBlank() && t.title.length <= 160) { "Task title must be 1–160 characters" }
        require(t.duration in 1..1440) { "Invalid task duration" }
        require(t.priority in 1..3) { "Invalid priority" }
        require(!t.fixed || t.start != null) { "Fixed tasks need a time" }
        require(t.start == null || (t.start in 0..1439 && t.start + t.duration <= 1440)) { "Task extends beyond the selected day" }
    }
    fun overlap(a: Task,b: Task): Boolean = a.start != null && b.start != null && a.start < b.end!! && b.start < a.end!!
    fun arrange(input: List<Task>, p: Preferences): Plan {
        require(p.wake in 0..1439 && p.sleep in 1..1440 && p.wake < p.sleep) { "Invalid planning window" }
        require(input.size <= 40 && input.map { it.id }.distinct().size == input.size) { "Too many tasks or duplicate IDs" }
        input.forEach(::validate)
        val warnings = mutableListOf<String>()
        val occupied = input.filter { it.fixed || it.done }.toMutableList()
        val fixed = occupied.filter { it.start != null }
        for (i in fixed.indices) for (j in i+1 until fixed.size) if (overlap(fixed[i],fixed[j]))
            warnings += "Conflict: ${fixed[i].title} / ${fixed[j].title}"
        fixed.filter { it.start!! < p.wake || it.end!! > p.sleep }.forEach { warnings += "Outside planning hours: ${it.title}" }
        val pending = input.filter { !it.fixed && !it.done }.sortedByDescending { it.priority }
        for (task in pending) {
            fun fits(s: Int): Boolean = s >= p.wake && s <= p.sleep-task.duration && occupied.none { overlap(task.copy(start=s),it) }
            val preferred = task.start?.takeIf(::fits)
            val candidates = (listOf(p.wake) + occupied.mapNotNull { it.end }).distinct().sorted()
            val slot = preferred ?: candidates.firstOrNull(::fits)
            occupied += task.copy(start=slot)
            if (slot == null) warnings += "No available time: ${task.title}"
        }
        return Plan(occupied.sortedWith(compareBy<Task> { it.start ?: Int.MAX_VALUE }.thenBy { it.title }),warnings)
    }
    fun parseTime(s: String): Int {
        val parts=s.trim().split(":")
        require(parts.size==2 && parts.all { it.isNotEmpty() && it.all(Char::isDigit) }) { "Use HH:mm (24-hour time)" }
        val h=parts[0].toInt(); val m=parts[1].toInt()
        require(h in 0..23 && m in 0..59) { "Invalid time" }
        return h*60+m
    }
    fun time(m: Int?): String = if (m == null) "Unscheduled" else "%02d:%02d".format(java.util.Locale.ROOT,m/60,m%60)
}
