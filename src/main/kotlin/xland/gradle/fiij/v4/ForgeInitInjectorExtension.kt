package xland.gradle.fiij.v4

import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Optional

abstract class ForgeInitInjectorExtension {
    /**
     * Must be a valid Java package name in **slashed form**.
     *
     * It is suggested to use a NanoID: `[a-zA-Z_$][a-zA-Z0-9_$]{N-1}`, where `N` can be
     * 21 or so.
     *
     * See: [JLS §6.1](https://docs.oracle.com/javase/specs/jls/se25/html/jls-6.html#jls-6.1),
     * [JLS §3.8](https://docs.oracle.com/javase/specs/jls/se25/html/jls-3.html#jls-3.8)
     *
     * @see Character.isJavaIdentifierPart
     * @see Package.getName
     */
    @get:Input
    abstract val stubPackage: Property<String>

    @get:Input
    abstract val modId: Property<String>

    @get:Input
    @get:Optional
    abstract val mainEntrypoints: ListProperty<Invocation>

    @get:Input
    @get:Optional
    abstract val clientEntrypoints: ListProperty<Invocation>

    @get:Input
    @get:Optional
    abstract val serverEntrypoints: ListProperty<Invocation>

    @JvmOverloads
    fun mainEntrypoint(owner: String, name: String = "init", descriptor: String = "()V", isInterface: Boolean = false, type: Invocation.Type = Invocation.Type.STATIC) {
        mainEntrypoints.add(Invocation(type, owner, name, descriptor, isInterface))
    }

    @JvmOverloads
    fun clientEntrypoint(owner: String, name: String = "init", descriptor: String = "()V", isInterface: Boolean = false, type: Invocation.Type = Invocation.Type.STATIC) {
        clientEntrypoints.add(Invocation(type, owner, name, descriptor, isInterface))
    }

    @JvmOverloads
    fun serverEntrypoint(owner: String, name: String = "init", descriptor: String = "()V", isInterface: Boolean = false, type: Invocation.Type = Invocation.Type.STATIC) {
        serverEntrypoints.add(Invocation(type, owner, name, descriptor, isInterface))
    }

    @get:Input
    abstract val targetEnvironments: SetProperty<TargetEnvironmentSpec<*>>

    fun targetEnvironment(spec: TargetEnvironmentSpec<*>): Unit = targetEnvironments.add(spec)
    fun targetEnvironments(vararg specs: TargetEnvironmentSpec<*>): Unit = specs.forEach(::targetEnvironment)
    fun targetEnvironments(specs: Iterable<TargetEnvironmentSpec<*>>): Unit = specs.forEach(::targetEnvironment)
    fun targetEnvironment(spec: String): Unit = targetEnvironment(TargetEnvironmentSpec.of(spec))
    fun targetEnvironments(vararg specs: String): Unit = specs.forEach(::targetEnvironment)
    fun targetForge(spec: String): Unit = targetEnvironment(TargetEnvironmentSpec.ofForge(spec))
    fun targetNeo(spec: String): Unit = targetEnvironment(TargetEnvironmentSpec.ofNeo(spec))
    fun targetAllForge(): Unit = targetEnvironments(TargetEnvironmentSpec.allForge())
    fun targetAllNeo(): Unit = targetEnvironments(TargetEnvironmentSpec.allNeo())
    fun targetAllEnvironments(): Unit = targetEnvironments(TargetEnvironmentSpec.all())

    @get:Input
    abstract val initConditionalHooks: ListProperty<ConditionalHook>

    @get:Input
    abstract val commonConditionalHooks: ListProperty<ConditionalHook>

    @get:Input
    abstract val clientConditionalHooks: ListProperty<ConditionalHook>

    @get:Input
    abstract val serverConditionalHooks: ListProperty<ConditionalHook>

    fun initConditionalHook(predicateFactory: InvocationFactory, hookFactory: InvocationFactory): Unit =
        initConditionalHooks.add(ConditionalHookImpl(predicateFactory, hookFactory))

    fun commonConditionalHook(predicateFactory: InvocationFactory, hookFactory: InvocationFactory): Unit =
        commonConditionalHooks.add(ConditionalHookImpl(predicateFactory, hookFactory))

    fun clientConditionalHook(predicateFactory: InvocationFactory, hookFactory: InvocationFactory): Unit =
        clientConditionalHooks.add(ConditionalHookImpl(predicateFactory, hookFactory))

    fun serverConditionalHook(predicateFactory: InvocationFactory, hookFactory: InvocationFactory): Unit =
        serverConditionalHooks.add(ConditionalHookImpl(predicateFactory, hookFactory))
}