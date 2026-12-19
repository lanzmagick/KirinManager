package com.lanzmagick.kirinmanager.patch.engine

import com.lanzmagick.kirinmanager.patch.api.PatchDescriptor
import com.lanzmagick.kirinmanager.patch.api.PatchTargetContext

data class PatchPlanResult(
    val orderedPatches: List<PatchDescriptor>,
    val autoIncludedIds: Set<String>,
    val errors: List<String>,
) {
    val isValid: Boolean
        get() = errors.isEmpty() && orderedPatches.isNotEmpty()
}

/** Resolves a selection into dependency-first order. This only previews a plan. */
object PatchPlanResolver {
    fun resolve(
        availablePatches: List<PatchDescriptor>,
        selectedIds: Set<String>,
        targetPackage: String,
        targetVersion: String,
        targetContext: PatchTargetContext? = null,
    ): PatchPlanResult {
        val errors = linkedSetOf<String>()
        if (selectedIds.isEmpty()) errors += "Select at least one patch."
        if (targetPackage.isBlank()) errors += "Select an imported target application."

        val grouped = availablePatches.groupBy(PatchDescriptor::id)
        grouped.filterValues { it.size > 1 }.keys.forEach { duplicateId ->
            errors += "Patch ID '$duplicateId' is provided more than once."
        }
        if (errors.isNotEmpty()) return PatchPlanResult(emptyList(), emptySet(), errors.toList())

        val patchesById = availablePatches.associateBy(PatchDescriptor::id)
        val states = mutableMapOf<String, VisitState>()
        val ordered = mutableListOf<PatchDescriptor>()
        val stack = mutableListOf<String>()

        fun visit(id: String) {
            when (states[id]) {
                VisitState.COMPLETE -> return
                VisitState.VISITING -> {
                    val cycleStart = stack.indexOf(id).coerceAtLeast(0)
                    val cycle = (stack.drop(cycleStart) + id).joinToString(" -> ")
                    errors += "Dependency cycle detected: $cycle"
                    return
                }
                null -> Unit
            }

            val patch = patchesById[id]
            if (patch == null) {
                errors += "Selected patch or dependency '$id' is unavailable."
                return
            }

            if (patch.targetPackage != targetPackage) {
                errors += "Patch '${patch.id}' targets ${patch.targetPackage}, not $targetPackage."
            }
            if (patch.supportedAppVersions.isNotEmpty() && targetVersion !in patch.supportedAppVersions) {
                errors += "Patch '${patch.id}' does not support app version $targetVersion."
            }
            if (patch.compatibility != null && targetContext == null) {
                errors += "Patch '${patch.id}' requires full APK/device compatibility context."
            } else if (targetContext != null) {
                val compatibility = PatchCompatibilityEvaluator.evaluate(patch, targetContext)
                compatibility.reasons.forEach { reason ->
                    errors += "Patch '${patch.id}' is not compatible: $reason"
                }
            }

            states[id] = VisitState.VISITING
            stack += id
            patch.dependencies.sorted().forEach(::visit)
            stack.removeAt(stack.lastIndex)
            states[id] = VisitState.COMPLETE
            ordered += patch
        }

        selectedIds.sorted().forEach(::visit)

        val resolvedIds = ordered.map(PatchDescriptor::id).toSet()
        val checkedConflicts = mutableSetOf<Pair<String, String>>()
        ordered.forEach { patch ->
            patch.conflicts.filter { it in resolvedIds }.forEach { conflictId ->
                val pair = listOf(patch.id, conflictId).sorted()
                val key = pair[0] to pair[1]
                if (checkedConflicts.add(key)) {
                    errors += "Patches '${key.first}' and '${key.second}' conflict."
                }
            }
        }

        val distinctOrdered = ordered.distinctBy(PatchDescriptor::id)
        val autoIncluded = distinctOrdered.map(PatchDescriptor::id).filterNot(selectedIds::contains).toSet()
        return PatchPlanResult(distinctOrdered, autoIncluded, errors.toList())
    }

    /**
     * Resolves metadata dependencies and then evaluates every selected/dependency
     * against the inspected APK and device. Unknown facts never pass a constraint.
     */
    fun resolve(
        availablePatches: List<PatchDescriptor>,
        selectedIds: Set<String>,
        target: PatchTargetContext,
    ): PatchPlanResult {
        return resolve(
            availablePatches = availablePatches,
            selectedIds = selectedIds,
            targetPackage = target.packageName,
            targetVersion = target.versionName,
            targetContext = target,
        )
    }

    private enum class VisitState { VISITING, COMPLETE }
}
