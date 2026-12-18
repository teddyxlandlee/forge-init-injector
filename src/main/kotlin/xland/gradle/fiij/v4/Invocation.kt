package xland.gradle.fiij.v4

import org.jetbrains.annotations.Contract
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.Handle
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes

data class Invocation @JvmOverloads constructor(
    val type: Type,
    val owner: String,
    val name: String,
    val descriptor: String,
    val isInterface: Boolean = false,
): java.io.Serializable {
    init {
        val asmDescriptor = org.objectweb.asm.Type.getType(descriptor)  // implicit check first char

        val asmIsMethod = asmDescriptor.sort == org.objectweb.asm.Type.METHOD
        val typeIsMethod = !type.isFieldAccess
        require(asmIsMethod == typeIsMethod) {
            "" +
                    "Invocation type is $type (${if (typeIsMethod) "method" else "field"} access), but " +
                    "descriptor is $descriptor (${if (asmIsMethod) "method" else "field"} access)"
        }

        if (type == Type.CONSTRUCTOR) {
            require("<init>" == name) {
                "Constructor member name must be <init>, got $name"
            }
            require("V" == asmDescriptor.returnType.descriptor) {
                "Constructor of $owner must return void, got $descriptor"
            }
        }
    }

    enum class Type(internal val tag: Int, internal val opcode: Int, internal val isFieldAccess: Boolean, internal val capturesThis: Boolean) {
        FIELD_GETTER(Opcodes.H_GETFIELD, Opcodes.GETFIELD, true, true),
        STATIC_FIELD_GETTER(Opcodes.H_GETSTATIC, Opcodes.GETSTATIC, true, false),
        FIELD_SETTER(Opcodes.H_PUTFIELD, Opcodes.PUTFIELD, true, true),
        STATIC_FIELD_SETTER(Opcodes.H_PUTSTATIC, Opcodes.PUTSTATIC, true, false),
        VIRTUAL(Opcodes.H_INVOKEVIRTUAL, Opcodes.INVOKEVIRTUAL, false, true),
        STATIC(Opcodes.H_INVOKESTATIC, Opcodes.INVOKESTATIC, false, false),
        SPECIAL(Opcodes.H_INVOKESPECIAL, Opcodes.INVOKESPECIAL, false, true),
        CONSTRUCTOR(Opcodes.H_NEWINVOKESPECIAL, -1, false, false),
        INTERFACE(Opcodes.H_INVOKEINTERFACE, Opcodes.INVOKEINTERFACE, false, true),
        ;
    }

    internal fun toAsmHandle() = Handle(
        type.tag, owner, name, descriptor, isInterface
    )

    /**
     * Visit a field/method instruction for this invocation if [type] is not [Type.CONSTRUCTOR], or
     * visit an `invokedynamic` instruction to [bootstrapHandle] if [type] is [Type.CONSTRUCTOR] and
     * [bootstrapHandle] is not `null`.
     * In other words, if [bootstrapHandle] is not `null`, this method always returns `true`.
     *
     * [The bootstrap method][bootstrapHandle] must take exactly one extra BSM argument assignable to [java.lang.invoke.MethodHandle],
     * and the [java.lang.invoke.CallSite] it returns should target this argument directly. Here is a suggested implementation:
     * ```java
     *     public static CallSite invoke(MethodHandles.Lookup lookup, String name, MethodType type, MethodHandle target) {
     *         Objects.requireNonNull(type);
     *         if (!type.equals(target.type())) throw new IllegalArgumentException("Type mismatch between 'type' and 'target'");
     *         return new ConstantCallSite(target);
     *     }
     * ```
     *
     * Callers who own the owning [ClassVisitor] of the [method visitor][visitor] may generate the BSM lazily within the class,
     * where argument checks inside the BSM may be omitted:
     * ```kotlin
     *     while (!invocation.accept(visitor, bootstrapHandle)) {
     *         bootstrapHandle = newHandle(className, classVisitor)
     *     }
     * ```
     *
     * @return `true` for success, `false` for failure.
     */
    @Contract("_, null -> _; _, !null -> true")
    internal fun accept(visitor: MethodVisitor, bootstrapHandle: Handle?): Boolean = if (type.opcode == -1) {
        if (bootstrapHandle == null) {
            false
        } else {
            visitor.visitInvokeDynamicInsn("_", asMethodHandleType(), bootstrapHandle, toAsmHandle())
            true
        }
    } else {
        if (type.isFieldAccess) {
            visitor.visitFieldInsn(type.opcode, owner, name, descriptor)
        } else {
            visitor.visitMethodInsn(type.opcode, owner, name, descriptor, isInterface)
        }
        true
    }

    internal fun asMethodHandleType(): String = when {
        type.isFieldAccess -> "()$descriptor"
        type == Type.CONSTRUCTOR -> buildString {
            append(descriptor.dropLast(1))
            append('L')
            append(owner)
            append(';')
        }
        else -> descriptor
    }
}
