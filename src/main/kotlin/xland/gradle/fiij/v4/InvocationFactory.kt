package xland.gradle.fiij.v4

import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.MethodVisitor
import xland.gradle.fiij.v4.factories.ClassLoadedPredicateFactory

fun interface InvocationFactory: java.io.Serializable {
    /**
     * Emits an [Invocation] using the [environment].
     * The returned invocation may be existing or new-generated.
     *
     * The generator calls `create` immediately before injecting the returned `Invocation`.
     * Any direct bytecode emission to [MethodGenEnvironment.currentMethod] during
     * `create` is unsupported and may result in reordered or invalid bytecode.
     *
     * **Implementation Note:** the [ClassVisitor] and [MethodVisitor]
     * have the flag [COMPUTE_FRAMES][org.objectweb.asm.ClassWriter.COMPUTE_FRAMES]
     * set.
     */
    fun create(environment: MethodGenEnvironment): Invocation

    companion object {
        /**
         * Used as [ConditionalHook.predicateFactory]. Emits a method equivalent to this:
         * ```java
         *     private static boolean isClassLoaded() {
         *         try {
         *             Class.forName(CLASSNAME, false, MethodHandles.lookup().lookupClass().getClassLoader());
         *             return true;
         *         } catch (ClassNotFoundException e) {
         *             return false;
         *         }
         *     }
         * ```
         *
         * Before emitting the method, [classname] is transformed to **dotted** format
         * so that [Class.forName] can accept it.
         *
         * The implementation emits a new method in [MethodGenEnvironment.currentClass] via
         * [MethodGenEnvironment.newMethod].
         * The emitted method is guaranteed to be [static][org.objectweb.asm.Opcodes.ACC_STATIC],
         * [private][org.objectweb.asm.Opcodes.ACC_PRIVATE] and [synthetic][org.objectweb.asm.Opcodes.ACC_SYNTHETIC].
         */
        @JvmStatic
        fun ofClassLoaded(classname: String): InvocationFactory = ClassLoadedPredicateFactory(classname)
    }
}

interface MethodGenEnvironment {
    val currentClass: Info<ClassVisitor>
    val currentMethod: Info<MethodVisitor>

    fun newClass(
        access: Int,
        superclass: String = "java/lang/Object",
        interfaces: Iterable<String>? = null,
        signature: String? = null,
        classVersion: Int = org.objectweb.asm.Opcodes.V1_8,
        sourceFileValue: String? = null,
    ): Info<ClassVisitor>

    fun newClass(access: Int) = newClass(access, signature = null)

    fun newMethod(
        descriptor: String, access: Int,
        signature: String? = null, exceptions: Iterable<String>? = null
    ): Info<MethodVisitor>

    fun newMethod(descriptor: String, access: Int): Info<MethodVisitor> =
        newMethod(descriptor, access, null, null)

    interface Info<V> {
        val name: String
        val visitor: V
    }
}