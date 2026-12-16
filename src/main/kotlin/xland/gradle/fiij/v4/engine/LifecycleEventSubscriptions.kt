package xland.gradle.fiij.v4.engine

import xland.gradle.fiij.v4.ConditionalHook
import xland.gradle.fiij.v4.ForgeInitInjectorExtension
import xland.gradle.fiij.v4.Invocation
import xland.gradle.fiij.v4.TargetEnvironment
import xland.gradle.fiij.v4.unwrap

import org.objectweb.asm.Type as AsmType

internal class LifecycleEventSubscriptions(
    config: ForgeInitInjectorExtension,
    internal val side: TargetEnvironment.SetupEvents.Side,
) {
    internal val entrypoints: Collection<Invocation> = config.getEntrypoints(side)
    internal val conditionalHooks: Collection<ConditionalHook> = config.getConditionalHooks(side)
    internal val targetEnvironments: Set<TargetEnvironment> = config.internalTargetEnvironments
}

internal val ForgeInitInjectorExtension.subscriptionsMap: Collection<LifecycleEventSubscriptions>
    get() = TargetEnvironment.SetupEvents.Side.entries.map { side ->
        LifecycleEventSubscriptions(this, side)
    }

internal class ListenerClassSkeleton(
    internal val setupEvents: TargetEnvironment.SetupEvents,
    internal val enqueueAttemptStrategy: EnqueueAttemptStrategy,
    internal val busAnnotations: Collection<BusAnnotation>,
    internal val subscribeAnnotations: Collection<AsmType>,
) {
    internal enum class EnqueueAttemptStrategy {
        ENQUEUE,
        DIRECT,
        TRY,
    }

    internal data class BusAnnotation(val annotationType: AsmType, val busType: AsmType?)
}

internal val Collection<LifecycleEventSubscriptions>.skeletons: List<ListenerClassSkeleton>
    get() {
        val allEnvs: Set<TargetEnvironment> = flatMapTo(mutableSetOf()) {
            it.targetEnvironments
        }
        if (allEnvs.isEmpty()) return emptyList()

        // Group by (common, client, server) triple; all envs in the same group share identical setup events.
        return allEnvs.groupBy { env ->
            Triple(
                env.setupEvents.common,
                env.setupEvents.client,
                env.setupEvents.server,
            )
        }.values.map { envs: List<TargetEnvironment> ->
            val first = envs.first()
            val strategy = when {
                envs.all { it.canEnqueueWork }  -> ListenerClassSkeleton.EnqueueAttemptStrategy.ENQUEUE
                envs.none { it.canEnqueueWork } -> ListenerClassSkeleton.EnqueueAttemptStrategy.DIRECT
                else -> ListenerClassSkeleton.EnqueueAttemptStrategy.TRY
            }

            ListenerClassSkeleton(
                setupEvents = first.setupEvents,
                enqueueAttemptStrategy = strategy,
                busAnnotations = mergeBusAnnotations(envs),
                subscribeAnnotations = envs.mapTo(mutableSetOf()) { it.subscribeEventAnnotationType },
            )
        }
    }

/**
 * Merge [TargetEnvironment.busSubscriberAnnotationType] / [TargetEnvironment.busType] by annotationType:
 * - Only null busType present → keep [annotationType -> null]
 * - Exactly 1 non-null busType (possibly alongside null) → keep that non-null, drop the null
 * - ≥2 distinct non-null busTypes → keep all of them
 */
private fun mergeBusAnnotations(
    envs: Collection<TargetEnvironment>,
): List<ListenerClassSkeleton.BusAnnotation> {
    val byAnnType = mutableMapOf<AsmType, MutableSet<AsmType?>>()
    for (env in envs) {
        byAnnType.getOrPut(env.busSubscriberAnnotationType) { mutableSetOf() }.add(env.busType)
    }

    return byAnnType.flatMap { (annType, busTypes) ->
        val nonNull = busTypes.filterNotNull().distinct()
        when (nonNull.size) {
            0 -> listOf(ListenerClassSkeleton.BusAnnotation(annType, null))
            1 -> listOf(ListenerClassSkeleton.BusAnnotation(annType, nonNull.single()))
            else -> {
                // TODO: multiple distinct non-null busTypes for the same annotationType; warning not implemented yet
                nonNull.map { bt -> ListenerClassSkeleton.BusAnnotation(annType, bt) }
            }
        }
    }
}

internal val ForgeInitInjectorExtension.internalTargetEnvironments: Set<TargetEnvironment> get() =
    this.targetEnvironments.get().mapTo(mutableSetOf()) { it.unwrap() }

internal fun ForgeInitInjectorExtension.getEntrypoints(
    side: TargetEnvironment.SetupEvents.Side
): List<Invocation> = when (side) {
    TargetEnvironment.SetupEvents.Side.COMMON -> mainEntrypoints.get()
    TargetEnvironment.SetupEvents.Side.CLIENT -> clientEntrypoints.get()
    TargetEnvironment.SetupEvents.Side.SERVER -> serverEntrypoints.get()
}

internal fun ForgeInitInjectorExtension.getConditionalHooks(
    side: TargetEnvironment.SetupEvents.Side
): List<ConditionalHook> = when (side) {
    TargetEnvironment.SetupEvents.Side.COMMON -> commonConditionalHooks.get()
    TargetEnvironment.SetupEvents.Side.CLIENT -> clientConditionalHooks.get()
    TargetEnvironment.SetupEvents.Side.SERVER -> serverConditionalHooks.get()
}
