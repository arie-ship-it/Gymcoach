package com.arie.gymcoach.core

enum class ExerciseType { STRENGTH, INTERVALS }

/** How the weight is spoken: per side of a bar, total on a machine, or no weight. */
enum class WeightMode { NONE, PER_SIDE, TOTAL }

data class SetSpec(val reps: Int, val weight: Double?)

data class Exercise(
    val id: String,
    val group: String,
    val name: String,
    val aliases: List<String>,
    val type: ExerciseType = ExerciseType.STRENGTH,
    val weightMode: WeightMode = WeightMode.TOTAL,
    val warmup: Boolean = true,
    val sets: List<SetSpec> = emptyList(),
    /** Icon shown on the workout map: an emoji, unless [imagePath] (a photo) is set. */
    val icon: String = "🏋️",
    val imagePath: String? = null,
    /** Manual overrides; null = automatic by reps. */
    val setSec: Int? = null,
    val restSec: Int? = null,
    // Interval (treadmill) settings
    val sprintSec: Int = 45,
    val walkSec: Int = 180,
    val cycles: Int = 6,
    val incline: Double = 11.0,
    val speed: Double = 10.0,
)

data class Plan(val exercises: List<Exercise>, val updatedAt: Long = 0L)

object DefaultPlan {
    fun create(): Plan = Plan(
        listOf(
            Exercise(
                id = "chest", icon = "🏋️", group = "חזה", name = "לחיצת חזה במוט חופשי",
                aliases = listOf("לחיצת חזה", "חזה", "בנץ'", "בנץ", "bench"),
                weightMode = WeightMode.PER_SIDE,
                sets = listOf(
                    SetSpec(6, 17.5), SetSpec(6, 17.5), SetSpec(6, 17.5),
                    SetSpec(8, 15.0), SetSpec(10, 12.5),
                ),
            ),
            Exercise(
                id = "back", icon = "🧗", group = "גב", name = "פולי עליון באחיזה רחבה",
                aliases = listOf("פולי עליון", "פולי", "גב"),
                sets = listOf(
                    SetSpec(6, 60.0), SetSpec(6, 52.0), SetSpec(6, 52.0),
                    SetSpec(8, 45.0), SetSpec(10, 45.0),
                ),
            ),
            Exercise(
                id = "legs", icon = "🦵", group = "רגליים", name = "לחיצת רגליים במכונה",
                aliases = listOf("לחיצת רגליים", "לחיצת רגלים", "רגליים", "רגלים", "לג פרס"),
                sets = listOf(SetSpec(8, 110.0), SetSpec(8, 110.0), SetSpec(8, 100.0), SetSpec(8, 100.0)),
            ),
            Exercise(
                id = "shoulders", icon = "🙆", group = "כתפיים", name = "לחיצת כתפיים במכונה",
                aliases = listOf("לחיצת כתפיים", "כתפיים", "כתף"),
                sets = List(3) { SetSpec(8, 35.0) },
            ),
            Exercise(
                id = "biceps", icon = "💪", group = "יד קדמית", name = "כפיפת מרפק במוט W",
                aliases = listOf("יד קדמית", "מוט W", "מוט דבליו", "בייספס", "ביספס", "כפיפת מרפק", "כפיפות מרפק"),
                sets = List(3) { SetSpec(8, 7.5) },
            ),
            Exercise(
                id = "triceps", icon = "🦾", group = "יד אחורית", name = "פשיטת מרפק בכבל",
                aliases = listOf("יד אחורית", "פשיטת מרפק", "פשיטות מרפק", "טרייספס", "טריספס"),
                sets = List(3) { SetSpec(8, 43.0) },
            ),
            Exercise(
                id = "abs", icon = "🧘", group = "בטן", name = "כפיפות גו",
                aliases = listOf("כפיפות גו", "בטן"),
                weightMode = WeightMode.NONE, warmup = false,
                sets = List(3) { SetSpec(15, null) },
            ),
            Exercise(
                id = "cardio", icon = "🏃", group = "אירובי", name = "אינטרוולים במסילה",
                aliases = listOf("אירובי", "מסילה", "הליכון", "אינטרוולים", "ספרינט"),
                type = ExerciseType.INTERVALS, weightMode = WeightMode.NONE, warmup = false,
                sprintSec = 45, walkSec = 180, cycles = 6, incline = 11.0, speed = 10.0,
            ),
        ),
    )
}
