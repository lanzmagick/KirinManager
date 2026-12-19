package com.lanzmagick.kirinmanager.patch.api

sealed interface PatchOptionDefinition {
    val id: String
    val label: String
    val description: String
}

data class TogglePatchOption(
    override val id: String,
    override val label: String,
    override val description: String = "",
    val defaultValue: Boolean,
) : PatchOptionDefinition

data class TextPatchOption(
    override val id: String,
    override val label: String,
    override val description: String = "",
    val defaultValue: String,
    val minLength: Int = 0,
    val maxLength: Int = 256,
) : PatchOptionDefinition

data class PatchOptionChoice(
    val value: String,
    val label: String,
)

data class ChoicePatchOption(
    override val id: String,
    override val label: String,
    override val description: String = "",
    val choices: List<PatchOptionChoice>,
    val defaultValue: String,
) : PatchOptionDefinition

data class SliderPatchOption(
    override val id: String,
    override val label: String,
    override val description: String = "",
    val minValue: Double,
    val maxValue: Double,
    val step: Double,
    val defaultValue: Double,
) : PatchOptionDefinition

data class ColorPatchOption(
    override val id: String,
    override val label: String,
    override val description: String = "",
    val defaultValue: String,
) : PatchOptionDefinition

sealed interface PatchOptionValue {
    data class Toggle(val value: Boolean) : PatchOptionValue
    data class Text(val value: String) : PatchOptionValue
    data class Choice(val value: String) : PatchOptionValue
    data class Slider(val value: Double) : PatchOptionValue
    data class Color(val value: String) : PatchOptionValue
}

data class PatchOptionValidationResult(
    val errors: List<String>,
) {
    val isValid: Boolean
        get() = errors.isEmpty()
}

/** Validates option schemas and user overrides before they reach a patch runtime. */
object PatchOptionValidator {
    private val OPTION_ID_PATTERN = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,79}")
    private val COLOR_PATTERN = Regex("#(?:[A-Fa-f0-9]{6}|[A-Fa-f0-9]{8})")

    fun validateDefinitions(options: List<PatchOptionDefinition>): PatchOptionValidationResult {
        val errors = mutableListOf<String>()
        val duplicateIds = options.groupBy(PatchOptionDefinition::id)
            .filterValues { it.size > 1 }
            .keys
        duplicateIds.sorted().forEach { errors += "Duplicate option ID: $it" }

        options.forEach { option ->
            if (!OPTION_ID_PATTERN.matches(option.id)) {
                errors += "Option ID '${option.id}' must be 1–80 safe characters."
            }
            if (option.label.isBlank() || option.label.length > 120) {
                errors += "Option '${option.id}' must have a label of 1–120 characters."
            }
            if (option.description.length > 1_000) {
                errors += "Option '${option.id}' description exceeds 1,000 characters."
            }

            when (option) {
                is TogglePatchOption -> Unit

                is TextPatchOption -> {
                    if (option.minLength < 0 || option.maxLength < option.minLength ||
                        option.maxLength > 4_096
                    ) {
                        errors += "Text option '${option.id}' has invalid length limits."
                    }
                    if (option.defaultValue.length !in option.minLength..option.maxLength) {
                        errors += "Text option '${option.id}' default is outside its length limits."
                    }
                }

                is ChoicePatchOption -> {
                    if (option.choices.isEmpty() || option.choices.size > 100) {
                        errors += "Choice option '${option.id}' must contain 1–100 choices."
                    }
                    val choiceValues = option.choices.map(PatchOptionChoice::value)
                    if (choiceValues.any(String::isBlank) || choiceValues.any { it.length > 128 }) {
                        errors += "Choice option '${option.id}' contains an invalid value."
                    }
                    if (choiceValues.distinct().size != choiceValues.size) {
                        errors += "Choice option '${option.id}' contains duplicate values."
                    }
                    if (option.choices.any { it.label.isBlank() || it.label.length > 120 }) {
                        errors += "Choice option '${option.id}' contains an invalid label."
                    }
                    if (option.defaultValue !in choiceValues) {
                        errors += "Choice option '${option.id}' default is not one of its choices."
                    }
                }

                is SliderPatchOption -> {
                    val intervals = (option.maxValue - option.minValue) / option.step
                    if (!option.minValue.isFinite() || !option.maxValue.isFinite() ||
                        !option.step.isFinite() || !option.defaultValue.isFinite() ||
                        option.minValue >= option.maxValue || option.step <= 0.0 ||
                        option.minValue !in -MAX_SLIDER_ABS_VALUE..MAX_SLIDER_ABS_VALUE ||
                        option.maxValue !in -MAX_SLIDER_ABS_VALUE..MAX_SLIDER_ABS_VALUE ||
                        !intervals.isFinite() || intervals > MAX_SLIDER_INTERVALS ||
                        kotlin.math.abs(intervals - kotlin.math.round(intervals)) > STEP_EPSILON
                    ) {
                        errors += "Slider option '${option.id}' has invalid bounds or step."
                    } else if (option.defaultValue !in option.minValue..option.maxValue ||
                        !isAlignedToStep(option.defaultValue, option.minValue, option.step)
                    ) {
                        errors += "Slider option '${option.id}' default is outside its range or step."
                    }
                }

                is ColorPatchOption -> {
                    if (!COLOR_PATTERN.matches(option.defaultValue)) {
                        errors += "Color option '${option.id}' default must be #RRGGBB or #AARRGGBB."
                    }
                }
            }
        }

        return PatchOptionValidationResult(errors.distinct())
    }

    fun defaultValueFor(option: PatchOptionDefinition): PatchOptionValue = when (option) {
        is TogglePatchOption -> PatchOptionValue.Toggle(option.defaultValue)
        is TextPatchOption -> PatchOptionValue.Text(option.defaultValue)
        is ChoicePatchOption -> PatchOptionValue.Choice(option.defaultValue)
        is SliderPatchOption -> PatchOptionValue.Slider(option.defaultValue)
        is ColorPatchOption -> PatchOptionValue.Color(option.defaultValue)
    }

    fun defaultValues(definitions: List<PatchOptionDefinition>): Map<String, PatchOptionValue> =
        definitions.associate { it.id to defaultValueFor(it) }

    fun validateValues(
        definitions: List<PatchOptionDefinition>,
        values: Map<String, PatchOptionValue>,
    ): PatchOptionValidationResult {
        val errors = validateDefinitions(definitions).errors.toMutableList()
        val definitionsById = definitions.associateBy(PatchOptionDefinition::id)

        values.keys.filterNot(definitionsById::containsKey).sorted().forEach {
            errors += "Unknown option value: $it"
        }

        values.forEach { (id, value) ->
            val definition = definitionsById[id] ?: return@forEach
            val valid = when {
                definition is TogglePatchOption && value is PatchOptionValue.Toggle -> true

                definition is TextPatchOption && value is PatchOptionValue.Text ->
                    value.value.length in definition.minLength..definition.maxLength

                definition is ChoicePatchOption && value is PatchOptionValue.Choice ->
                    definition.choices.any { it.value == value.value }

                definition is SliderPatchOption && value is PatchOptionValue.Slider ->
                    value.value.isFinite() &&
                        value.value in definition.minValue..definition.maxValue &&
                        isAlignedToStep(value.value, definition.minValue, definition.step)

                definition is ColorPatchOption && value is PatchOptionValue.Color ->
                    COLOR_PATTERN.matches(value.value)

                else -> false
            }

            if (!valid) errors += "Value for option '$id' has the wrong type or is outside its allowed range."
        }

        return PatchOptionValidationResult(errors.distinct())
    }

    private fun isAlignedToStep(value: Double, minimum: Double, step: Double): Boolean {
        val steps = (value - minimum) / step
        return kotlin.math.abs(steps - kotlin.math.round(steps)) <= STEP_EPSILON
    }

    private const val STEP_EPSILON = 1e-6
    private const val MAX_SLIDER_INTERVALS = 1_000.0
    private const val MAX_SLIDER_ABS_VALUE = 1_000_000.0
}
