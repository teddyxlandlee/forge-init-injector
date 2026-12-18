package xland.gradle.fiij.v4.engine

import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Handle
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import xland.gradle.fiij.v4.Invocation
import xland.gradle.fiij.v4.MethodGenEnvironment
import java.io.Closeable
import java.nio.file.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.writeBytes

import org.objectweb.asm.Type as AsmType

internal class SingleClassGenSession(
    private val rootDir: Path,
    private val className: String,  // in internal form
    access: Int,
    superclass: String = "java/lang/Object",
    interfaces: Iterable<String>? = null,
    signature: String? = null,
    classVersion: Int = Opcodes.V1_8,

    private val modId: String,
): Closeable, MethodGenEnvironment.Info<ClassVisitor> {
    private val cw = ClassWriter(ClassWriter.COMPUTE_FRAMES)
    override val visitor: ClassVisitor get() = cw
    override val name: String get() = className

    init {
        cw.visit(
            classVersion, access, className, signature, superclass,
            interfaces?.toList()?.toTypedArray()
        )
    }

    private val isInterface: Boolean = (access and Opcodes.ACC_INTERFACE) != 0

    private val methodNameFactory = newIdentifierFactory()

    fun newMethod(
        descriptor: String, access: Int,
        signature: String? = null, exceptions: Iterable<String>? = null
    ): MethodGenEnvironment.Info<MethodVisitor> {
        val methodName: String = methodNameFactory.next()
        val mv = visitor.visitMethod(
            access, methodName, descriptor, signature,
            exceptions?.toList()?.toTypedArray()
        )
        return MethodInfoImpl(methodName, mv)
    }

    private var closed: Boolean = false

    @Throws(java.io.IOException::class)
    override fun close() {
        if (closed) return
        val bytes = cw.toByteArray()
        rootDir.resolve("${name}.class").createParentDirectories().writeBytes(bytes)
        closed = true
    }

    private var invocationBsmHandle: Handle? = null

    private fun addInvocationCallTo(invocation: Invocation, mv: MethodVisitor) {
        while (!invocation.accept(mv, invocationBsmHandle)) {
            invocationBsmHandle = newBsmHandle()
        }
    }

    private fun newBsmHandle(): Handle {
        val (name, visitor) = newMethod(
            descriptor = INVOCATION_BSM_DESC,
            access = Opcodes.ACC_PRIVATE or Opcodes.ACC_STATIC or Opcodes.ACC_SYNTHETIC,
        )
        visitor.visitCode()
        visitor.visitTypeInsn(Opcodes.NEW, CONSTANT_CALL_SITE)
        visitor.visitInsn(Opcodes.DUP)
        visitor.visitVarInsn(Opcodes.ALOAD, 3)  // MethodHandle target
        visitor.visitMethodInsn(Opcodes.INVOKESPECIAL, CONSTANT_CALL_SITE, INIT_NAME, "(Ljava/lang/invoke/MethodHandle;)V", false)
        visitor.visitInsn(Opcodes.ARETURN)
        visitor.visitMaxs(3, 3)
        visitor.visitEnd()

        return Handle(
            Opcodes.H_INVOKESTATIC, this.className, name, INVOCATION_BSM_DESC, this.isInterface
        )
    }

    /**
     * Inject all required parameters of [invocation] and [add][addInvocationCallTo] it to [mv].
     *
     * If the invocation captures `this`, caller should ensure that [mv] is non-static and that
     * `invocation.owner` is assignable to the current class.
     *
     * Caller should ensure that the static-ness of [mv] is consistent with [isMethodStatic].
     *
     * Caller should consume its return value on their own. This method does not [pop][popInstruction]
     * the return value for you.
     *
     * See [injectArgumentTo] for argument injection rules.
     */
    fun injectInvocationTo(invocation: Invocation, mv: MethodVisitor, isMethodStatic: Boolean) {
        if (invocation.type.capturesThis) {
            require(!isMethodStatic) { "Invocation $invocation is being injected to a static method" }
            mv.visitVarInsn(Opcodes.ALOAD, 0)
        }
        AsmType.getArgumentTypes(invocation.descriptor).forEach {
            injectArgumentTo(it, mv, isMethodStatic)
        }

        addInvocationCallTo(invocation, mv)
    }

    /**
     * Argument injection rule (besides captured `this`):
     * - [String]: mod ID
     * - [Class]: current class
     * - [Object]: this object if [isMethodStatic] is `true`, or `null` if [isMethodStatic] is `false`
     * - [java.lang.invoke.MethodHandles.Lookup]: lookup of the class
     * - else: a zero value for the type (i.e. `null` for references and arrays, `0`/`false` for primitives)
     */
    private fun injectArgumentTo(argType: AsmType, mv: MethodVisitor, isMethodStatic: Boolean) {
        when (argType.descriptor) {
            "Ljava/lang/String" -> mv.visitLdcInsn(modId)
            "Ljava/lang/Class" -> mv.visitLdcInsn(AsmType.getObjectType(this.className))
//            "Ljava/lang/Object" if !isMethodStatic -> ...
            "Ljava/lang/Object" -> {
                if (isMethodStatic) mv.visitInsn(Opcodes.ACONST_NULL)
                else mv.visitVarInsn(Opcodes.ALOAD, 0)
            }
            "Ljava/lang/invoke/MethodHandles\$Lookup" -> mv.visitMethodInsn(
                Opcodes.INVOKESTATIC, "java/lang/invoke/MethodHandles", "lookup",
                "()Ljava/lang/invoke/MethodHandles\$Lookup;", false
            )
            else -> when (argType.sort) {
                AsmType.BOOLEAN, AsmType.CHAR, AsmType.BYTE, AsmType.SHORT, AsmType.INT ->
                    mv.visitInsn(Opcodes.ICONST_0)
                AsmType.FLOAT -> mv.visitInsn(Opcodes.FCONST_0)
                AsmType.LONG -> mv.visitInsn(Opcodes.LCONST_0)
                AsmType.DOUBLE -> mv.visitInsn(Opcodes.DCONST_0)
                AsmType.ARRAY, AsmType.OBJECT -> mv.visitInsn(Opcodes.ACONST_NULL)
                else -> throw IllegalArgumentException("Bad argument type: $argType")
            }
        }
    }
}

// CallSite invoke(MethodHandles.Lookup lookup, String name, MethodType type, MethodHandle target)
private const val INVOCATION_BSM_DESC = "(Ljava/lang/invoke/MethodHandles\$Lookup;Ljava/lang/String;" +
        "Ljava/lang/invoke/MethodType;" +
        "Ljava/lang/invoke/MethodHandle;)Ljava/lang/invoke/CallSite;"
private const val CONSTANT_CALL_SITE = "java/lang/invoke/ConstantCallSite"

internal const val INIT_NAME = "<init>"

private operator fun <V> MethodGenEnvironment.Info<V>.component1() = name
private operator fun <V> MethodGenEnvironment.Info<V>.component2() = visitor

internal val Invocation.returnType: AsmType get() = when {
    type.isFieldAccess -> AsmType.getType(descriptor)
    else -> AsmType.getReturnType(descriptor)
}

internal val Invocation.popInstruction: Int get() = when (returnType.size) {
    0 -> Opcodes.NOP
    1 -> Opcodes.POP
    2 -> Opcodes.POP2
    else -> throw IllegalArgumentException("Malformed returnType: $returnType")
}
