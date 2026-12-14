package com.arie.gymcoach.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.arie.gymcoach.core.nutrition.Choice
import com.arie.gymcoach.core.nutrition.ChoiceItem
import com.arie.gymcoach.core.nutrition.DayCond
import com.arie.gymcoach.core.nutrition.DayLog
import com.arie.gymcoach.core.nutrition.DefaultMenu
import com.arie.gymcoach.core.nutrition.Food
import com.arie.gymcoach.core.nutrition.FoodCat
import com.arie.gymcoach.core.nutrition.FoodDb
import com.arie.gymcoach.core.nutrition.LogEntry
import com.arie.gymcoach.core.nutrition.LoggedItem
import com.arie.gymcoach.core.nutrition.Macros
import com.arie.gymcoach.core.nutrition.MealOption
import com.arie.gymcoach.core.nutrition.MealSlot
import com.arie.gymcoach.core.nutrition.Menu
import com.arie.gymcoach.core.nutrition.Portion
import com.arie.gymcoach.core.nutrition.Quota
import com.arie.gymcoach.core.nutrition.Recipe
import com.arie.gymcoach.core.nutrition.Target
import com.arie.gymcoach.core.nutrition.TargetKind
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

private fun File.writeAtomic(text: String) {
    val tmp = File(parentFile, "$name.tmp")
    tmp.writeText(text)
    tmp.renameTo(this)
}

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
private fun JSONArray.strings(): List<String> = (0 until length()).map { getString(it) }

/** Built-in foods plus foods the user added. */
class FoodStore(private val ctx: Context) {
    private val file get() = File(ctx.filesDir, "foods_custom.json")

    fun custom(): List<Food> = if (!file.exists()) emptyList() else runCatching {
        JSONArray(file.readText()).objects().map { o ->
            val units = o.optJSONObject("units") ?: JSONObject()
            Food(
                id = o.getString("id"), name = o.getString("name"), aliases = o.getJSONArray("aliases").strings(),
                kcal = o.getDouble("kcal"), protein = o.getDouble("p"), carbs = o.getDouble("c"), fat = o.getDouble("f"),
                cat = FoodCat.valueOf(o.optString("cat", "OTHER")),
                units = units.keys().asSequence().associateWith { units.getDouble(it) },
                defaultUnit = o.optString("unit", "גרם"), defaultAmount = o.optDouble("amount", 100.0), custom = true,
            )
        }
    }.getOrDefault(emptyList())

    /** Custom foods first so they win over built-ins with the same alias. */
    fun all(): List<Food> {
        val c = custom()
        val ids = c.map { it.id }.toSet()
        return c + FoodDb.defaults.filter { it.id !in ids }
    }

    fun saveCustom(list: List<Food>) {
        file.writeAtomic(JSONArray().apply {
            list.forEach { f ->
                put(JSONObject().apply {
                    put("id", f.id); put("name", f.name); put("aliases", JSONArray(f.aliases))
                    put("kcal", f.kcal); put("p", f.protein); put("c", f.carbs); put("f", f.fat); put("cat", f.cat.name)
                    put("units", JSONObject().apply { f.units.forEach { (k, v) -> put(k, v) } })
                    put("unit", f.defaultUnit); put("amount", f.defaultAmount)
                })
            }
        }.toString(1))
    }

    fun add(f: Food) = saveCustom(custom().filter { it.id != f.id } + f.copy(custom = true))
    fun delete(id: String) = saveCustom(custom().filter { it.id != id })
}

/** The trainer's menu (editable). */
class MenuStore(private val ctx: Context) {
    private val file get() = File(ctx.filesDir, "menu.json")

    fun load(): Menu = if (!file.exists()) DefaultMenu.create() else
        runCatching { fromJson(JSONObject(file.readText())) }.getOrElse { DefaultMenu.create() }

    fun save(m: Menu) = file.writeAtomic(toJson(m).toString(1))
    fun reset() { file.delete() }

    companion object {
        fun toJson(m: Menu): JSONObject = JSONObject().apply {
            put("slots", JSONArray().apply {
                m.slots.forEach { s ->
                    put(JSONObject().apply {
                        put("id", s.id); put("name", s.name); put("time", s.time); put("optional", s.optional)
                        put("cond", s.cond.name); put("note", s.note)
                        put("options", JSONArray().apply {
                            s.options.forEach { o ->
                                put(JSONObject().apply {
                                    put("name", o.name)
                                    put("portions", JSONArray().apply {
                                        o.portions.forEach { p ->
                                            put(JSONObject().apply {
                                                put("id", p.id); put("name", p.name)
                                                put("choices", JSONArray().apply {
                                                    p.choices.forEach { c ->
                                                        put(JSONObject().apply {
                                                            put("label", c.label)
                                                            put("items", JSONArray().apply {
                                                                c.items.forEach { i -> put(JSONObject().put("food", i.foodId).put("g", i.grams)) }
                                                            })
                                                        })
                                                    }
                                                })
                                            })
                                        }
                                    })
                                })
                            }
                        })
                    })
                }
            })
            put("quotas", JSONArray().apply {
                m.quotas.forEach { q ->
                    put(JSONObject().apply {
                        put("id", q.id); put("name", q.name); put("emoji", q.emoji); put("unit", q.unit)
                        put("target", q.target); put("max", q.max); put("cond", q.cond.name)
                        put("foods", JSONArray(q.foodIds)); put("gpu", q.gramsPerUnit); put("note", q.note)
                        put("notAtBreakfast", q.notAtBreakfast)
                    })
                }
            })
            put("free", m.free); put("forbidden", m.forbidden); put("notes", m.notes)
        }

        fun fromJson(o: JSONObject): Menu = Menu(
            slots = o.getJSONArray("slots").objects().map { s ->
                MealSlot(
                    s.getString("id"), s.getString("name"), s.getString("time"), s.optBoolean("optional"),
                    DayCond.valueOf(s.optString("cond", "ANY")),
                    s.getJSONArray("options").objects().map { op ->
                        MealOption(op.optString("name"), op.getJSONArray("portions").objects().map { p ->
                            Portion(p.getString("id"), p.getString("name"), p.getJSONArray("choices").objects().map { c ->
                                Choice(c.getString("label"), c.getJSONArray("items").objects().map { i ->
                                    ChoiceItem(i.getString("food"), i.getDouble("g"))
                                })
                            })
                        })
                    },
                    s.optString("note"),
                )
            },
            quotas = o.getJSONArray("quotas").objects().map { q ->
                Quota(
                    q.getString("id"), q.getString("name"), q.optString("emoji", "•"), q.getString("unit"),
                    q.getDouble("target"), q.optDouble("max", 0.0), DayCond.valueOf(q.optString("cond", "ANY")),
                    q.getJSONArray("foods").strings(), q.getDouble("gpu"), q.optString("note"), q.optBoolean("notAtBreakfast"),
                )
            },
            free = o.optString("free"), forbidden = o.optString("forbidden"), notes = o.optString("notes"),
        )
    }
}

/** What was eaten, one file per day. */
class FoodLogStore(private val ctx: Context) {
    private val dir get() = File(ctx.filesDir, "nutrition").apply { mkdirs() }

    companion object {
        fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        fun minutesNow(): Int = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }
    }

    fun load(date: String = today()): DayLog {
        val f = File(dir, "$date.json")
        if (!f.exists()) return DayLog(date, null, emptyList())
        return runCatching {
            val o = JSONObject(f.readText())
            DayLog(
                date,
                if (o.has("training")) o.getBoolean("training") else null,
                o.getJSONArray("entries").objects().map { e ->
                    LogEntry(e.getLong("time"), e.optString("text"), e.getJSONArray("items").objects().map { i ->
                        val t = i.getJSONObject("target")
                        LoggedItem(
                            i.getString("food"), i.getString("name"), i.getDouble("g"),
                            Macros(i.getDouble("kcal"), i.getDouble("p"), i.getDouble("c"), i.getDouble("f")),
                            Target(
                                TargetKind.valueOf(t.getString("kind")),
                                if (t.has("slot")) t.getString("slot") else null, t.optInt("opt"),
                                if (t.has("portion")) t.getString("portion") else null,
                                if (t.has("quota")) t.getString("quota") else null,
                            ),
                            if (i.has("note")) i.getString("note") else null,
                        )
                    })
                },
            )
        }.getOrDefault(DayLog(date, null, emptyList()))
    }

    fun save(d: DayLog) {
        val o = JSONObject().apply {
            d.trainingOverride?.let { put("training", it) }
            put("entries", JSONArray().apply {
                d.entries.forEach { e ->
                    put(JSONObject().apply {
                        put("time", e.time); put("text", e.text)
                        put("items", JSONArray().apply {
                            e.items.forEach { i ->
                                put(JSONObject().apply {
                                    put("food", i.foodId); put("name", i.name); put("g", i.grams)
                                    put("kcal", i.macros.kcal); put("p", i.macros.protein); put("c", i.macros.carbs); put("f", i.macros.fat)
                                    put("target", JSONObject().apply {
                                        put("kind", i.target.kind.name); i.target.slotId?.let { put("slot", it) }
                                        put("opt", i.target.optionIdx); i.target.portionId?.let { put("portion", it) }
                                        i.target.quotaId?.let { put("quota", it) }
                                    })
                                    i.note?.let { put("note", it) }
                                })
                            }
                        })
                    })
                }
            })
        }
        File(dir, "${d.date}.json").writeAtomic(o.toString())
    }

    fun add(entry: LogEntry, date: String = today()) {
        val d = load(date)
        save(d.copy(entries = d.entries + entry))
    }
}

class RecipeStore(private val ctx: Context) {
    private val file get() = File(ctx.filesDir, "recipes.json")

    fun all(): List<Recipe> = if (!file.exists()) emptyList() else runCatching {
        JSONArray(file.readText()).objects().map { o ->
            Recipe(
                o.getString("id"), o.getString("name"), o.optString("ingredients"),
                o.getJSONArray("items").objects().map { ChoiceItem(it.getString("food"), it.getDouble("g")) },
                o.optString("instructions"), if (o.has("photo")) o.getString("photo") else null,
                o.getJSONArray("tags").strings().toSet(),
            )
        }
    }.getOrDefault(emptyList())

    fun saveAll(list: List<Recipe>) = file.writeAtomic(JSONArray().apply {
        list.forEach { r ->
            put(JSONObject().apply {
                put("id", r.id); put("name", r.name); put("ingredients", r.ingredientsText)
                put("items", JSONArray().apply { r.items.forEach { put(JSONObject().put("food", it.foodId).put("g", it.grams)) } })
                put("instructions", r.instructions); r.photoPath?.let { put("photo", it) }
                put("tags", JSONArray(r.tags.toList()))
            })
        }
    }.toString(1))

    fun upsert(r: Recipe) {
        val list = all().toMutableList()
        val i = list.indexOfFirst { it.id == r.id }
        if (i >= 0) list[i] = r else list += r
        saveAll(list)
    }

    fun delete(id: String) = saveAll(all().filter { it.id != id })
}

/** Photos chosen by the user, copied into the app and scaled down. */
object Images {
    fun importImage(ctx: Context, uri: Uri, maxSide: Int = 720): String? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide * 2) sample *= 2
        val bmp = ctx.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val scale = maxSide.toFloat() / maxOf(bmp.width, bmp.height)
        val out = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
        val dir = File(ctx.filesDir, "images").apply { mkdirs() }
        val f = File(dir, "img_${System.currentTimeMillis()}.jpg")
        FileOutputStream(f).use { out.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        "images/${f.name}"
    }.getOrNull()

    fun file(ctx: Context, path: String?): File? = path?.let { File(ctx.filesDir, it) }?.takeIf { it.exists() }

    private val cache = HashMap<String, Bitmap>()

    fun load(ctx: Context, path: String?, size: Int): Bitmap? {
        val f = file(ctx, path) ?: return null
        val key = "${f.path}@$size"
        cache[key]?.let { return it }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, bounds)
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / sample > size * 2) sample *= 2
        val b = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        cache[key] = b
        return b
    }
}

/** Export / import everything the app stores, as one zip file. */
object Backup {
    fun export(ctx: Context, uri: Uri) {
        val root = ctx.filesDir
        ctx.contentResolver.openOutputStream(uri)?.use { os ->
            ZipOutputStream(os).use { zip ->
                root.walkTopDown().filter { it.isFile && !it.name.endsWith(".tmp") }.forEach { f ->
                    zip.putNextEntry(ZipEntry(f.relativeTo(root).path))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
                val prefs = ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE).all
                zip.putNextEntry(ZipEntry("_prefs.json"))
                zip.write(JSONObject().apply { prefs.forEach { (k, v) -> put(k, if (v is Set<*>) JSONArray(v.toList()) else v) } }
                    .toString().toByteArray())
                zip.closeEntry()
            }
        } ?: error("לא ניתן לכתוב לקובץ")
    }

    fun import(ctx: Context, uri: Uri): Int {
        val root = ctx.filesDir.canonicalFile
        var count = 0
        ctx.contentResolver.openInputStream(uri)?.use { ins ->
            ZipInputStream(ins).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.isDirectory) continue
                    if (e.name == "_prefs.json") {
                        val o = JSONObject(zip.readBytes().decodeToString())
                        val ed = ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE).edit()
                        o.keys().forEach { k ->
                            when (val v = o.get(k)) {
                                is Boolean -> ed.putBoolean(k, v)
                                is Int -> ed.putInt(k, v)
                                is Long -> ed.putLong(k, v)
                                is Double -> ed.putFloat(k, v.toFloat())
                                is JSONArray -> ed.putStringSet(k, v.strings().toSet())
                                is String -> ed.putString(k, v)
                            }
                        }
                        ed.apply()
                        continue
                    }
                    val out = File(root, e.name).canonicalFile
                    if (!out.path.startsWith(root.path + File.separator)) continue   // ignore unsafe paths
                    out.parentFile?.mkdirs()
                    out.outputStream().use { zip.copyTo(it) }
                    count++
                }
            }
        } ?: error("לא ניתן לקרוא את הקובץ")
        return count
    }
}

/** Is today a strength-training day? Manual choice for today, else a workout today, else the weekly schedule. */
object TrainingDay {
    fun isToday(ctx: Context): Boolean {
        FoodLogStore(ctx).load().trainingOverride?.let { return it }
        val todayStart = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        if (HistoryStore(ctx).list().any { it.startedAt >= todayStart && it.records.any { r -> r.completed } }) return true
        return Calendar.getInstance().get(Calendar.DAY_OF_WEEK) in Prefs(ctx).trainingDays
    }

    fun setToday(ctx: Context, training: Boolean) {
        val s = FoodLogStore(ctx)
        val d = s.load()
        s.save(d.copy(trainingOverride = training))
    }
}
