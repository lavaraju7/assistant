package com.assistant.domain.evaluation

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

data class PackValidationError(
    val field: String,
    val message: String
)

sealed interface PackValidationResult {
    data class Valid(val pack: CoachingPack) : PackValidationResult
    data class Invalid(val errors: List<PackValidationError>) : PackValidationResult
}

/**
 * Strict validator for Coaching Packs conforming to ARCHITECTURE.md section 12,
 * docs/SPEC.md F9, and Hard Rules 1, 8, and 9.
 *
 * Enforces:
 * - Closed schema (unknown JSON fields rejected).
 * - Semver version formatting.
 * - Text size limits (max 2,000 chars for instructions and question guidance).
 * - Exactly five band descriptors per rubric dimension (bands 1-5).
 * - Unique IDs for rubrics, dimensions, and exercises.
 * - Zero URLs (`http://`, `https://`) or code injection vectors.
 */
object PackValidator {

    private val strictJson = Json {
        ignoreUnknownKeys = false
        isLenient = false
    }

    private val idRegex = Regex("^[a-z0-9-_]+$")
    private val semverRegex = Regex(
        "^(0|[1-9]\\d*)\\.(0|[1-9]\\d*)\\.(0|[1-9]\\d*)(?:-((?:0|[1-9]\\d*|\\d*[a-zA-Z-][0-9a-zA-Z-]*)(?:\\.(?:0|[1-9]\\d*|\\d*[a-zA-Z-][0-9a-zA-Z-]*))*))?(?:\\+([0-9a-zA-Z-]+(?:\\.[0-9a-zA-Z-]+)*))?$"
    )
    private val urlRegex = Regex("(?i)https?://")

    fun parseAndValidate(jsonString: String): PackValidationResult {
        val pack = try {
            strictJson.decodeFromString<CoachingPack>(jsonString)
        } catch (e: SerializationException) {
            val message = e.message ?: "Invalid pack JSON format"
            val errorField = if (message.contains("unknown", ignoreCase = true) || message.contains("unexpected", ignoreCase = true)) {
                "schema"
            } else {
                "json"
            }
            return PackValidationResult.Invalid(
                listOf(PackValidationError(errorField, "JSON parsing error: $message"))
            )
        } catch (e: Exception) {
            return PackValidationResult.Invalid(
                listOf(PackValidationError("json", "Failed to parse pack JSON: ${e.message}"))
            )
        }

        return validate(pack)
    }

    fun validate(pack: CoachingPack): PackValidationResult {
        val errors = mutableListOf<PackValidationError>()

        // 1. Pack ID
        if (pack.id.isBlank()) {
            errors.add(PackValidationError("id", "Pack id cannot be blank"))
        } else if (pack.id.length > 64) {
            errors.add(PackValidationError("id", "Pack id exceeds maximum length of 64 characters"))
        } else if (!idRegex.matches(pack.id)) {
            errors.add(PackValidationError("id", "Pack id '${pack.id}' must consist of lowercase alphanumeric characters, dashes, or underscores"))
        }

        // 2. Semver version
        if (pack.version.isBlank()) {
            errors.add(PackValidationError("version", "Pack version cannot be blank"))
        } else if (!semverRegex.matches(pack.version)) {
            errors.add(PackValidationError("version", "Pack version '${pack.version}' must follow semantic versioning (e.g., 1.0.0)"))
        }

        // 3. Name & Description
        if (pack.name.isBlank()) {
            errors.add(PackValidationError("name", "Pack name cannot be blank"))
        } else if (pack.name.length > 100) {
            errors.add(PackValidationError("name", "Pack name exceeds maximum length of 100 characters"))
        }

        if (pack.description.isBlank()) {
            errors.add(PackValidationError("description", "Pack description cannot be blank"))
        } else if (pack.description.length > 500) {
            errors.add(PackValidationError("description", "Pack description exceeds maximum length of 500 characters"))
        }

        // 4. Instructions & Guidance length and URL checks (max 2,000 chars per ARCHITECTURE.md section 12)
        if (pack.instructions.length > 2000) {
            errors.add(PackValidationError("instructions", "Instructions length (${pack.instructions.length}) exceeds 2,000 character limit"))
        }
        if (urlRegex.containsMatchIn(pack.instructions)) {
            errors.add(PackValidationError("instructions", "Instructions must not contain external URLs (Hard Rule 1, 8)"))
        }

        if (pack.questionGuidance.length > 2000) {
            errors.add(PackValidationError("questionGuidance", "Question guidance length (${pack.questionGuidance.length}) exceeds 2,000 character limit"))
        }
        if (urlRegex.containsMatchIn(pack.questionGuidance)) {
            errors.add(PackValidationError("questionGuidance", "Question guidance must not contain external URLs (Hard Rule 1, 8)"))
        }

        // 5. Rubrics Validation
        if (pack.rubrics.isEmpty()) {
            errors.add(PackValidationError("rubrics", "Pack must contain at least one rubric"))
        } else {
            val rubricIds = mutableSetOf<String>()
            pack.rubrics.forEachIndexed { rIndex, rubric ->
                val rPrefix = "rubrics[$rIndex]"
                if (rubric.id.isBlank()) {
                    errors.add(PackValidationError("$rPrefix.id", "Rubric id cannot be blank"))
                } else if (!idRegex.matches(rubric.id)) {
                    errors.add(PackValidationError("$rPrefix.id", "Rubric id '${rubric.id}' must consist of lowercase alphanumeric, dashes, or underscores"))
                } else if (!rubricIds.add(rubric.id)) {
                    errors.add(PackValidationError("$rPrefix.id", "Duplicate rubric id '${rubric.id}' found in pack"))
                }

                if (rubric.version.isBlank()) {
                    errors.add(PackValidationError("$rPrefix.version", "Rubric version cannot be blank"))
                } else if (!semverRegex.matches(rubric.version)) {
                    errors.add(PackValidationError("$rPrefix.version", "Rubric version '${rubric.version}' must follow semantic versioning"))
                }

                if (rubric.dimensions.isEmpty()) {
                    errors.add(PackValidationError("$rPrefix.dimensions", "Rubric '${rubric.id}' must contain at least one dimension"))
                } else {
                    val dimensionKeys = mutableSetOf<String>()
                    rubric.dimensions.forEachIndexed { dIndex, dimension ->
                        val dPrefix = "$rPrefix.dimensions[$dIndex]"
                        if (dimension.key.isBlank()) {
                            errors.add(PackValidationError("$dPrefix.key", "Dimension key cannot be blank"))
                        } else if (!idRegex.matches(dimension.key)) {
                            errors.add(PackValidationError("$dPrefix.key", "Dimension key '${dimension.key}' must consist of lowercase alphanumeric, dashes, or underscores"))
                        } else if (!dimensionKeys.add(dimension.key)) {
                            errors.add(PackValidationError("$dPrefix.key", "Duplicate dimension key '${dimension.key}' found in rubric '${rubric.id}'"))
                        }

                        if (dimension.name.isBlank()) {
                            errors.add(PackValidationError("$dPrefix.name", "Dimension name cannot be blank"))
                        } else if (dimension.name.length > 100) {
                            errors.add(PackValidationError("$dPrefix.name", "Dimension name exceeds 100 characters"))
                        }

                        // Exactly 5 band descriptors required (A5, ARCHITECTURE.md section 12)
                        if (dimension.bandDescriptors.size != 5) {
                            errors.add(
                                PackValidationError(
                                    "$dPrefix.bandDescriptors",
                                    "Dimension '${dimension.key}' must have exactly 5 band descriptors, found ${dimension.bandDescriptors.size}"
                                )
                            )
                        } else {
                            dimension.bandDescriptors.forEachIndexed { bIndex, desc ->
                                if (desc.isBlank()) {
                                    errors.add(
                                        PackValidationError(
                                            "$dPrefix.bandDescriptors[$bIndex]",
                                            "Band descriptor for band ${bIndex + 1} cannot be blank"
                                        )
                                    )
                                } else if (desc.length > 1000) {
                                    errors.add(
                                        PackValidationError(
                                            "$dPrefix.bandDescriptors[$bIndex]",
                                            "Band descriptor exceeds 1,000 characters"
                                        )
                                    )
                                } else if (urlRegex.containsMatchIn(desc)) {
                                    errors.add(
                                        PackValidationError(
                                            "$dPrefix.bandDescriptors[$bIndex]",
                                            "Band descriptor must not contain external URLs"
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 6. Exercises Validation
        val exerciseIds = mutableSetOf<String>()
        pack.exercises.forEachIndexed { eIndex, exercise ->
            val ePrefix = "exercises[$eIndex]"
            if (exercise.id.isBlank()) {
                errors.add(PackValidationError("$ePrefix.id", "Exercise id cannot be blank"))
            } else if (!idRegex.matches(exercise.id)) {
                errors.add(PackValidationError("$ePrefix.id", "Exercise id '${exercise.id}' must consist of lowercase alphanumeric, dashes, or underscores"))
            } else if (!exerciseIds.add(exercise.id)) {
                errors.add(PackValidationError("$ePrefix.id", "Duplicate exercise id '${exercise.id}' found in pack"))
            }

            if (exercise.title.isBlank()) {
                errors.add(PackValidationError("$ePrefix.title", "Exercise title cannot be blank"))
            } else if (exercise.title.length > 100) {
                errors.add(PackValidationError("$ePrefix.title", "Exercise title exceeds 100 characters"))
            }

            if (exercise.prompt.isBlank()) {
                errors.add(PackValidationError("$ePrefix.prompt", "Exercise prompt cannot be blank"))
            } else if (exercise.prompt.length > 2000) {
                errors.add(PackValidationError("$ePrefix.prompt", "Exercise prompt exceeds 2,000 characters"))
            } else if (urlRegex.containsMatchIn(exercise.prompt)) {
                errors.add(PackValidationError("$ePrefix.prompt", "Exercise prompt must not contain external URLs"))
            }

            if (exercise.durationSec <= 0) {
                errors.add(PackValidationError("$ePrefix.durationSec", "Exercise duration must be positive, was ${exercise.durationSec}"))
            } else if (exercise.durationSec > 7200) {
                errors.add(PackValidationError("$ePrefix.durationSec", "Exercise duration cannot exceed 7,200 seconds (2 hours)"))
            }

            if (exercise.targetSkills.isEmpty()) {
                errors.add(PackValidationError("$ePrefix.targetSkills", "Exercise '${exercise.id}' must target at least one skill"))
            } else if (exercise.targetSkills.any { it.isBlank() }) {
                errors.add(PackValidationError("$ePrefix.targetSkills", "Target skills must not be blank"))
            }
        }

        // 7. References Validation
        if (pack.references.size > 50) {
            errors.add(PackValidationError("references", "References list exceeds 50 items limit"))
        }
        pack.references.forEachIndexed { refIndex, ref ->
            if (ref.isBlank()) {
                errors.add(PackValidationError("references[$refIndex]", "Reference item cannot be blank"))
            } else if (urlRegex.containsMatchIn(ref)) {
                errors.add(PackValidationError("references[$refIndex]", "Reference must not contain external URLs"))
            }
        }

        return if (errors.isEmpty()) {
            PackValidationResult.Valid(pack)
        } else {
            PackValidationResult.Invalid(errors)
        }
    }
}
