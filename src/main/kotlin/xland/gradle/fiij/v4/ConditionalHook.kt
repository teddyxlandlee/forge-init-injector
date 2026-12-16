package xland.gradle.fiij.v4

/**
 * The [predicateFactory] Emits an [Invocation] which takes zero to multiple arguments and returns `boolean`.
 *
 * If the invocation returns `true`, the [hookFactory] is called.
 *
 * Arguments of [predicateFactory] and [hookFactory], if there are any, will be injected under a specific rule.
 *
 * **Implementation Note:** `predicateFactory` and `hookFactory` are evaluated right before their respective
 * invocations are injected. Implementations must not mutate the generator's `MethodVisitor` during
 * [create][InvocationFactory.create]; all bytecode emission should be expressed through the returned `Invocation`.
 */
interface ConditionalHook: java.io.Serializable {
    val predicateFactory: InvocationFactory

    val hookFactory: InvocationFactory
}

/* In 3.x the argument injection rule **was**:
 * - String -> modId
 * - Class -> current class
 * - Object -> this object
 * // actually local #0; static check is ignored. We need to expand such rule
 * // to virtual/special/interface/getfield/putfield calls.
 * - MethodHandles.Lookup -> call lookup
 * - else -> equivalent of MethodHandles.zero(type)
 */

internal class ConditionalHookImpl(
    override val predicateFactory: InvocationFactory,
    override val hookFactory: InvocationFactory
) : ConditionalHook
