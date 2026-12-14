package com.arie.gymcoach.data

import android.content.Context
import com.arie.gymcoach.core.DefaultPlan
import com.arie.gymcoach.core.Exercise
import com.arie.gymcoach.core.ExerciseType
import com.arie.gymcoach.core.Plan
import com.arie.gymcoach.core.SetRecord
import com.arie.gymcoach.core.SetSpec
import com.arie.gymcoach.core.StepKind
import com.arie.gymcoach.core.WeightMode
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** The training plan, stored as JSON on the device. */
class PlanStore(private val ctx: Context) {
    private val file get() = File(ctx.filesDir, "plan.json")

    fun load(): Plan {
        val f = file
        if (!f.exists()) return DefaultPlan.create().also { save(it) }
        return try { fromJson(JSONObject(f.readText())) } catch (e: Exception) { DefaultPlan.create() }
    }

    fun save(plan: Plan) {
        val tmp = File(ctx.filesDir, "plan.json.tmp")
        tmp.writeText(toJson(plan.copy(updatedAt = System.currentTimeMillis())).toString(2))
        tmp.renameTo(file)
    }

    fun resetToDefault() = save(DefaultPlan.create())

    companion object {
        fun toJson(p: Plan): JSONObject = JSONObject().apply {
            put("updatedAt", p.updatedAt)
            put("exercises", JSONArray().apply { p.exercises.forEach { put(exToJson(it)) } })
        }

        private fun exToJson(e: Exercise) = JSONObject().apply {
            put("id", e.id); put("group", e.group); put("name", e.name)
            put("aliases", JSONArray(e.aliases))
            put("type", e.type.name); put("weightMode", e.weightMode.name); put("warmup", e.warmup)
            put("sets", JSONArray().apply {
                e.sets.forEach { s -> put(JSONObject().apply { put("reps", s.reps); s.weight?.let { put("weight", it) } }) }
            })
            put("sprintSec", e.sprintSec); put("walkSec", e.walkSec); put("cycles", e.cycles)
            put("incline", e.incline); put("speed", e.speed)
            put("icon", e.icon)
            e.imagePath?.let { put("imagePath", it) }
            e.setSec?.let { put("setSec", it) }
            e.restSec?.let { put("restSec", it) }
        }

        fun fromJson(o: JSONObject): Plan {
            val arr = o.getJSONArray("exercises")
            val list = (0 until arr.length()).map { i ->
                val e = arr.getJSONObject(i)
                val sets = e.optJSONArray("sets") ?: JSONArray()
                val aliases = e.optJSONArray("aliases") ?: JSONArray()
                Exercise(
                    id = e.getString("id"), group = e.optString("group"), name = e.getString("name"),
                    aliases = (0 until aliases.length()).map { aliases.getString(it) },
                    type = ExerciseType.valueOf(e.optString("type", "STRENGTH")),
                    weightMode = WeightMode.valueOf(e.optString("weightMode", "TOTAL")),
                    warmup = e.optBoolean("warmup", true),
                    sets = (0 until sets.length()).map { k ->
                        val s = sets.getJSONObject(k)
                        SetSpec(s.getInt("reps"), if (s.has("weight")) s.getDouble("weight") else null)
                    },
                    sprintSec = e.optInt("sprintSec", 45), walkSec = e.optInt("walkSec", 180),
                    cycles = e.optInt("cycles", 6), incline = e.optDouble("incline", 11.0),
                    speed = e.optDouble("speed", 10.0),
                    icon = e.optString("icon").ifEmpty {
                        DefaultPlan.create().exercises.firstOrNull { it.id == e.getString("id") }?.icon ?: "🏋️"
                    },
                    imagePath = if (e.has("imagePath")) e.getString("imagePath") else null,
                    setSec = if (e.has("setSec")) e.getInt("setSec") else null,
                    restSec = if (e.has("restSec")) e.getInt("restSec") else null,
                )
            }
            return Plan(list, o.optLong("updatedAt"))
        }
    }
}

data class Session(
    val startedAt: Long,
    val endedAt: Long,
    val finished: Boolean,
    val records: List<SetRecord>,
)

/** Workout history: one JSON file per workout. */
class HistoryStore(private val ctx: Context) {
    private val dir get() = File(ctx.filesDir, "history").apply { mkdirs() }

    fun save(s: Session) {
        val o = JSONObject().apply {
            put("startedAt", s.startedAt); put("endedAt", s.endedAt); put("finished", s.finished)
            put("records", JSONArray().apply {
                s.records.forEach { r ->
                    put(JSONObject().apply {
                        put("exercise", r.exerciseName); put("kind", r.kind.name); put("setNo", r.setNo)
                        put("reps", r.reps); r.weight?.let { put("weight", it) }
                        put("weightMode", r.weightMode.name); put("startedAt", r.startedAtWall)
                        put("setSec", r.setSec); put("restPlannedSec", r.restPlannedSec)
                        put("restSec", r.restSec); put("restResets", r.restResets)
                        put("skipped", r.skipped); put("completed", r.completed)
                    })
                }
            })
        }
        val tmp = File(dir, "${s.startedAt}.tmp")
        tmp.writeText(o.toString())
        tmp.renameTo(File(dir, "${s.startedAt}.json"))
    }

    fun list(): List<Session> =
        (dir.listFiles { f -> f.name.endsWith(".json") } ?: emptyArray())
            .mapNotNull { runCatching { parse(JSONObject(it.readText())) }.getOrNull() }
            .sortedByDescending { it.startedAt }

    fun delete(startedAt: Long) { File(dir, "$startedAt.json").delete() }

    private fun parse(o: JSONObject): Session {
        val arr = o.getJSONArray("records")
        return Session(
            o.getLong("startedAt"), o.optLong("endedAt"), o.optBoolean("finished"),
            (0 until arr.length()).map { i ->
                val r = arr.getJSONObject(i)
                SetRecord(
                    exerciseName = r.getString("exercise"), kind = StepKind.valueOf(r.getString("kind")),
                    setNo = r.getInt("setNo"), reps = r.getInt("reps"),
                    weight = if (r.has("weight")) r.getDouble("weight") else null,
                    weightMode = WeightMode.valueOf(r.optString("weightMode", "TOTAL")),
                    startedAtWall = r.getLong("startedAt"), setSec = r.optInt("setSec"),
                    restPlannedSec = r.optInt("restPlannedSec"), restSec = r.optInt("restSec"),
                    restResets = r.optInt("restResets"), skipped = r.optBoolean("skipped"),
                    completed = r.optBoolean("completed"),
                )
            },
        )
    }
}

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE)
    var warnBeforeEnd: Boolean
        get() = sp.getBoolean("warn10", true)
        set(v) = sp.edit().putBoolean("warn10", v).apply()
    var speechRate: Float
        get() = sp.getFloat("rate", 1.0f)
        set(v) = sp.edit().putFloat("rate", v).apply()
    var keepScreenOn: Boolean
        get() = sp.getBoolean("screenOn", false)
        set(v) = sp.edit().putBoolean("screenOn", v).apply()
    var muted: Boolean
        get() = sp.getBoolean("muted", false)
        set(v) = sp.edit().putBoolean("muted", v).apply()
    /** Training weekdays, Calendar.SUNDAY=1 … SATURDAY=7. */
    var trainingDays: Set<Int>
        get() = sp.getStringSet("trainDays", emptySet())!!.mapNotNull { it.toIntOrNull() }.toSet()
        set(v) = sp.edit().putStringSet("trainDays", v.map { it.toString() }.toSet()).apply()

    companion object {
        const val RATE_SLOW = 0.8f
        const val RATE_NORMAL = 1.0f
        const val RATE_FAST = 1.25f
    }
}
