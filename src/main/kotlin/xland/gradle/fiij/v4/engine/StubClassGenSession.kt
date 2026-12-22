package xland.gradle.fiij.v4.engine

import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.Handle
import org.objectweb.asm.Label
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import xland.gradle.fiij.v4.*
import java.nio.file.Path
import org.objectweb.asm.Type as AsmType

internal class StubClassGenSession(
    private val config: ForgeInitInjectorExtension,
    private val destination: Path
): java.io.Closeable {
    private val classNameFactory = newIdentifierFactory()

    private val unboundSessions: MutableList<SingleClassGenSession> = mutableListOf()

    fun newClass(
        access: Int,
        superclass: String = "java/lang/Object",
        interfaces: Iterable<String>? = null,
        signature: String? = null,
        classVersion: Int = Opcodes.V1_8,
        sourceFileValue: String? = null,
    ): SingleClassGenSession {
        val className = "${config.stubPackage.get()}/${classNameFactory.next()}"
        val session = SingleClassGenSession(
            destination, className,
            access, superclass, interfaces, signature, classVersion,
            sourceFileValue,
            modId = config.modId.get()
        )

        unboundSessions.add(session)
        return session
    }

    fun run() {
        check(config.targetEnvironments.get().isNotEmpty()) {
            "At least one target environment need to be specified"
        }

        genModConstructor()

        val subscriptionsMap: Collection<LifecycleEventSubscriptions> = config.subscriptionsMap
        val skeletons: List<ListenerClassSkeleton> = subscriptionsMap.skeletons

        val transitClassInfo = genSubscriptionTransitClass(subscriptionsMap)
        if (transitClassInfo != null) {
            skeletons.forEach { sk ->
                genSkeleton(sk, transitClassInfo)
            }
        }
    }

    /**
     * Just need a class, all distinct mod annotations in [ForgeInitInjectorExtension.targetEnvironments],
     * and a no-arg public constructor for [ForgeInitInjectorExtension.initConditionalHooks].
     */
    private fun genModConstructor() {
        val annotationTypes: Set<AsmType> =
            config.internalTargetEnvironments.mapTo(mutableSetOf()) { env -> env.modAnnotationType }
        val modId: String = config.modId.get()
        val conditionalHooks: List<ConditionalHook> = config.initConditionalHooks.get()

        newClass(Opcodes.ACC_SUPER or Opcodes.ACC_PUBLIC).use { session ->
            val visitor = session.visitor

            annotationTypes.forEach { type ->
                visitor.visitAnnotation(type.descriptor, true).also { annotation ->
                    annotation.visit("value", modId)
                    annotation.visitEnd()
                }
            }

            visitor.visitMethod(Opcodes.ACC_PUBLIC, INIT_NAME, "()V", null, null).also { constructor ->
                constructor.visitCode()

                constructor.insertLineNumber(1)
                constructor.visitVarInsn(Opcodes.ALOAD, 0)
                constructor.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", INIT_NAME, "()V", false)

                val stackSize = maxOf(1, applyConditionalHooks(
                    session, constructor, conditionalHooks,
                    isMethodStatic = false,
                    startingLineNumber = 100,
                ))

                constructor.visitInsn(Opcodes.RETURN)
                constructor.visitMaxs(stackSize, 1)
                constructor.visitEnd()
            }
        }
    }

    /**
     * Batch all [conditionalHooks] in the [method] sequentially
     *
     * @return the stack size
     */
    private fun applyConditionalHooks(
        session: SingleClassGenSession,
        method: MethodVisitor,
        conditionalHooks: List<ConditionalHook>,
        isMethodStatic: Boolean,
        startingLineNumber: Int,
    ): Int {
        var stackSize = 1  // for the boolean

        val genEnv = MethodGenEnvironmentImpl(session, MethodInfoImpl(INIT_NAME, method))
        conditionalHooks.forEach { hook ->
            val predicateInvocation: Invocation = hook.predicateFactory.create(genEnv)
            check(predicateInvocation.returnType == AsmType.BOOLEAN_TYPE) {
                "predicateFactory should emit a method that returns boolean, got $predicateInvocation"
            }
            stackSize = maxOf(stackSize, predicateInvocation.stackSize)
            method.insertLineNumber(startingLineNumber)
            session.injectInvocationTo(predicateInvocation, method, isMethodStatic)
            val skipLabel = Label()
            method.visitJumpInsn(Opcodes.IFEQ, skipLabel)

            val hookInvocation = hook.hookFactory.create(genEnv)
            stackSize = maxOf(stackSize, hookInvocation.stackSize)
            method.insertLineNumber(startingLineNumber + 1)
            session.injectInvocationTo(hookInvocation, method, isMethodStatic)
            method.visitInsn(hookInvocation.popInstruction)

            method.visitLabel(skipLabel)
            method.visitFrame(Opcodes.F_SAME, -1, null, -1, null)
        }
        return stackSize
    }

    /**
     * Generates a synthetic, non-public class with `static void` methods:
     * - `common$<x>`
     * - `client$<y>`
     * - `server$<z>`
     *
     * where `x`, `y`, `z` are ordinals from zero. Each method bridges to one target.
     *
     * Since such method names contain `$`, they will never conflict with the method name factory.
     *
     * If there are no available targets, the transit class will not be generated and `null` is returned.
     *
     * All entrypoints and [ConditionalHook]s will be applied to this class. In other words, for all
     * registered [InvocationFactories][InvocationFactory], their [MethodGenEnvironment.currentClass] will
     * be pointered to this stub class.
     */
    private fun genSubscriptionTransitClass(subscriptionsMap: Collection<LifecycleEventSubscriptions>): SubscriptionTransitClassInfo? =
        if (subscriptionsMap.all { sub -> sub.entrypoints.isEmpty() && sub.conditionalHooks.isEmpty() }) {
            null
        } else newClass(Opcodes.ACC_SUPER or Opcodes.ACC_SYNTHETIC).use { session ->
            val counts: MutableMap<TargetEnvironment.SetupEvents.Side, UInt> = mutableMapOf()
            subscriptionsMap.forEach { sub ->
                var counter = 0u
                val transitLineNumber = sub.side.transitLineNumber

                sub.entrypoints.forEach { entrypoint: Invocation ->
                    val lineNumber = counter.toInt() * 10 + transitLineNumber
                    val transitMethodName = sub.side.transitMethodName(counter++)
                    session.visitor.visitMethod(
                        Opcodes.ACC_STATIC, transitMethodName,
                        "()V", null, null
                    ).also { mv ->
                        mv.visitCode()
                        mv.insertLineNumber(lineNumber)
                        session.injectInvocationTo(entrypoint, mv, true)
                        mv.visitInsn(entrypoint.popInstruction)
                        mv.visitInsn(Opcodes.RETURN)
                        mv.visitMaxs(entrypoint.stackSize, 0)
                        mv.visitEnd()
                    }
                }
                sub.conditionalHooks.forEach { conditionalHook: ConditionalHook ->
                    val lineNumber = counter.toInt() * 10 + transitLineNumber + 10_000
                    val transitMethodName = sub.side.transitMethodName(counter++)
                    session.visitor.visitMethod(
                        Opcodes.ACC_STATIC, transitMethodName,
                        "()V", null, null
                    ).also { mv ->
                        mv.visitCode()
                        val stackSize = applyConditionalHooks(
                            session = session,
                            method = mv,
                            // We don't want to batch all conditionalHooks in one method, so we separate them
                            conditionalHooks = listOf(conditionalHook),
                            isMethodStatic = true,
                            startingLineNumber = lineNumber,
                        )

                        mv.visitInsn(Opcodes.RETURN)
                        mv.visitMaxs(stackSize, 0)
                        mv.visitEnd()
                    }
                }

                counts[sub.side] = counter
            }

            SubscriptionTransitClassInfo(session.name, counts)
        }

    private class SubscriptionTransitClassInfo(
        val className: String,
        val commonCount: UInt,
        val clientCount: UInt,
        val serverCount: UInt,
    ) {
        val isEmpty: Boolean get() = commonCount == 0u && clientCount == 0u && serverCount == 0u

        fun countBySide(side: TargetEnvironment.SetupEvents.Side) = when (side) {
            TargetEnvironment.SetupEvents.Side.COMMON -> commonCount
            TargetEnvironment.SetupEvents.Side.CLIENT -> clientCount
            TargetEnvironment.SetupEvents.Side.SERVER -> serverCount
        }

        constructor(className: String, counts: Map<TargetEnvironment.SetupEvents.Side, UInt>): this(
            className,
            counts.getValue(TargetEnvironment.SetupEvents.Side.COMMON),
            counts.getValue(TargetEnvironment.SetupEvents.Side.CLIENT),
            counts.getValue(TargetEnvironment.SetupEvents.Side.SERVER),
        )
    }

    private fun genSkeleton(skeleton: ListenerClassSkeleton, info: SubscriptionTransitClassInfo) {
        if (info.isEmpty) return    // Forge event bus rejects empty subscribers

        val setupEvents = skeleton.setupEvents
        val enqueueAttemptStrategy = skeleton.enqueueAttemptStrategy
        val hookClassName = info.className

        newClass(Opcodes.ACC_PUBLIC or Opcodes.ACC_SUPER).use { session ->
            val visitor = session.visitor

            skeleton.busAnnotations.forEach { (annotationType: AsmType, busType: AsmType?) ->
                visitor.visitAnnotation(annotationType.descriptor, true).also { av ->
                    av.visit("modid", config.modId.get())
                    if (busType != null) {
                        av.visitEnum("bus", busType.descriptor, "MOD")
                    }
                    av.visitEnd()
                }
            }

            val directHook: RegisterHook = { mv, hookMethodName, _ ->
                // we already know the hook class is not an interface
                mv.visitMethodInsn(
                    Opcodes.INVOKESTATIC, hookClassName, hookMethodName,
                    "()V", false
                )
            }

            val enqueueHook: RegisterHook = { mv, hookMethodName, setupEvent ->
                mv.pushRunnableLambda(hookClassName, hookMethodName)
                mv.visitVarInsn(Opcodes.ALOAD, 0)   // the event reference
                mv.visitInsn(Opcodes.SWAP)
                mv.invokeEnqueueWork(setupEvent)
                mv.visitInsn(Opcodes.POP)
            }

            TargetEnvironment.SetupEvents.Side.entries.forEach { side ->
                val hookCount: UInt = info.countBySide(side)
                if (hookCount == 0u) return@forEach     // skip empty event listener

                val setupEvent: AsmType = setupEvents.bySide(side)

                val registerHook: RegisterHook = when (enqueueAttemptStrategy) {
                    ListenerClassSkeleton.EnqueueAttemptStrategy.DIRECT -> directHook
                    ListenerClassSkeleton.EnqueueAttemptStrategy.ENQUEUE -> enqueueHook
                    ListenerClassSkeleton.EnqueueAttemptStrategy.TRY -> {
                        // make a synthetic method: static (Runnable, SetupEvent) -> void
                        val bridgeDescriptor: String = AsmType.getMethodDescriptor(
                            AsmType.VOID_TYPE,
                            AsmType.getObjectType("java/lang/Runnable"), setupEvent
                        )
                        val baseLineNumber: Int = side.enqueueLineNumber

                        val methodInfo = session.newMethod(
                            descriptor = bridgeDescriptor,
                            access = Opcodes.ACC_PRIVATE or Opcodes.ACC_STATIC or Opcodes.ACC_SYNTHETIC
                        )
                        methodInfo.visitor.also { bridgeVisitor ->
                            val enqueueStart = Label()
                            val directStart = Label()
                            bridgeVisitor.visitCode()

                            bridgeVisitor.visitTryCatchBlock(enqueueStart, directStart, directStart, NO_SUCH_METHOD_ERROR)
                            bridgeVisitor.visitLabel(enqueueStart)
                            bridgeVisitor.visitLineNumber(baseLineNumber, enqueueStart)
                            bridgeVisitor.visitVarInsn(Opcodes.ALOAD, 1)    // event
                            bridgeVisitor.visitVarInsn(Opcodes.ALOAD, 0)    // runnable
                            bridgeVisitor.invokeEnqueueWork(setupEvent)
                            bridgeVisitor.visitInsn(Opcodes.POP)
                            bridgeVisitor.visitInsn(Opcodes.RETURN)

                            bridgeVisitor.visitLabel(directStart)
                            bridgeVisitor.visitLineNumber(baseLineNumber + 1, directStart)
                            bridgeVisitor.visitFrame(
                                Opcodes.F_SAME1, -1, null, -1,
                                arrayOf("java/lang/Object") // since we immediately pop it out
                            )
                            bridgeVisitor.visitInsn(Opcodes.POP)
                            bridgeVisitor.visitVarInsn(Opcodes.ALOAD, 0)    // runnable
                            bridgeVisitor.visitMethodInsn(
                                Opcodes.INVOKEINTERFACE, "java/lang/Runnable",
                                "run", "()V", true
                            )
                            bridgeVisitor.visitInsn(Opcodes.RETURN)
                            bridgeVisitor.visitMaxs(2, 2)
                            bridgeVisitor.visitEnd()
                        }

                        val bridgeName = methodInfo.name

                        ({ mv, hookMethodName, _ ->
                            mv.pushRunnableLambda(hookClassName, hookMethodName)
                            mv.visitVarInsn(Opcodes.ALOAD, 0)   // event
                            mv.visitMethodInsn(
                                Opcodes.INVOKESTATIC, session.name,
                                bridgeName, bridgeDescriptor, false
                            )
                        })
                    }
                }

                val mv = session.newMethod(
                    descriptor = AsmType.getMethodDescriptor(AsmType.VOID_TYPE, setupEvent),
                    access = Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC
                ).visitor

                skeleton.subscribeAnnotations.forEach { ann ->
                    mv.visitAnnotation(ann.descriptor, true).visitEnd()
                }
                mv.visitCode()

                val subscriberLineNumber: Int = side.subscriberLineNumber

                for (x in 0u..<hookCount) {
                    mv.insertLineNumber(subscriberLineNumber + x.toInt())

                    val targetMethodName = side.transitMethodName(x)
                    registerHook(mv, targetMethodName, setupEvent)
                }

                mv.visitInsn(Opcodes.RETURN)
                mv.visitMaxs(2, 1)
                mv.visitEnd()
            }
        }
    }

    override fun close() {
        unboundSessions.forEach { it.close() }
    }

    private inner class MethodGenEnvironmentImpl(
        override val currentClass: SingleClassGenSession,
        override val currentMethod: MethodGenEnvironment.Info<MethodVisitor>,
    ): MethodGenEnvironment {
        override fun newClass(
            access: Int,
            superclass: String,
            interfaces: Iterable<String>?,
            signature: String?,
            classVersion: Int,
            sourceFileValue: String?,
        ): MethodGenEnvironment.Info<ClassVisitor> = this@StubClassGenSession.newClass(
            access, superclass, interfaces, signature, classVersion, sourceFileValue
        )

        override fun newMethod(
            descriptor: String,
            access: Int,
            signature: String?,
            exceptions: Iterable<String>?
        ): MethodGenEnvironment.Info<MethodVisitor> = currentClass.newMethod(
            descriptor, access, signature, exceptions
        )

    }
}

private typealias RegisterHook = (mv: MethodVisitor, hookMethodName: String, setupEvent: AsmType) -> Unit

/** Pushes an `invokedynamic` to [java.lang.invoke.LambdaMetafactory.metafactory] */
internal fun MethodVisitor.pushRunnableLambda(
    targetOwner: String, targetName: String,
    targetDesc: String = "()V", targetIsInterface: Boolean = false) {
    visitInvokeDynamicInsn(
        "run", "()Ljava/lang/Runnable;",
        Handle(
            Opcodes.H_INVOKESTATIC, "java/lang/invoke/LambdaMetafactory", "metafactory",
            "(Ljava/lang/invoke/MethodHandles\$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;" +
                    "Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodHandle;Ljava/lang/invoke/MethodType;" +
                    ")Ljava/lang/invoke/CallSite;",
            false
        ),
        /*itfMethodType*/AsmType.getMethodType("()V"),
        /*implementation*/Handle(Opcodes.H_INVOKESTATIC, targetOwner, targetName, targetDesc, targetIsInterface),
        /*dynMethodType*/AsmType.getMethodType("()V")
    )
}

internal fun MethodVisitor.invokeEnqueueWork(setupEvent: AsmType) {
    visitMethodInsn(
        Opcodes.INVOKEVIRTUAL, setupEvent.internalName, "enqueueWork",
        "(Ljava/lang/Runnable;)Ljava/util/concurrent/CompletableFuture;", false
    )
}

/** Internal name of [NoSuchMethodError] */
private const val NO_SUCH_METHOD_ERROR = "java/lang/NoSuchMethodError"

internal val TargetEnvironment.SetupEvents.Side.enqueueLineNumber: Int get() =
    55_000 + this.ordinal * 300

internal val TargetEnvironment.SetupEvents.Side.subscriberLineNumber: Int get() =
    2000 + this.ordinal * 300

internal val TargetEnvironment.SetupEvents.Side.transitLineNumber: Int get() =
    30_000 + this.ordinal * 3_000   // 3x_xxx for entrypoints, 4x_xxx for conditional_hooks

internal fun MethodVisitor.insertLineNumber(line: Int): Unit = Label().let {
    visitLabel(it)
    visitLineNumber(line, it)
}

internal val Invocation.stackSize: Int get() = when (type) {
    Invocation.Type.FIELD_GETTER -> 1           // (T) -> R
    Invocation.Type.STATIC_FIELD_GETTER -> 1    // () -> R
    Invocation.Type.FIELD_SETTER -> 2           // (T, U) -> void
    Invocation.Type.STATIC_FIELD_SETTER -> 1    // (T) -> void
    Invocation.Type.VIRTUAL, Invocation.Type.SPECIAL, Invocation.Type.INTERFACE,
    Invocation.Type.CONSTRUCTOR ->
        // For constructor, the `1` is from extra return value (the MethodHandle is never loaded to stack)
        // For others, the `1` is from the captured this
        maxOf(1, stackSizeOfMethodType(descriptor))
    Invocation.Type.STATIC -> stackSizeOfMethodType(descriptor)
}

private fun stackSizeOfMethodType(descriptor: String): Int {
    val methodType = AsmType.getMethodType(descriptor)
    return maxOf(methodType.returnType.size, methodType.argumentTypes.sumOf { it.size })
}
