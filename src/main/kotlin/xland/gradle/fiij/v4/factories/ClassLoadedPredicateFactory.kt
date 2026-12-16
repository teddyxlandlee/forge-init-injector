package xland.gradle.fiij.v4.factories

import org.objectweb.asm.Label
import org.objectweb.asm.Opcodes
import xland.gradle.fiij.v4.Invocation
import xland.gradle.fiij.v4.InvocationFactory
import xland.gradle.fiij.v4.MethodGenEnvironment

internal class ClassLoadedPredicateFactory(classname: String): InvocationFactory, java.io.Serializable {
    private val classname = classname.replace('/', '.')

    override fun create(environment: MethodGenEnvironment): Invocation {
        val lineNumberBase = classname.hashCode().mod(1000) * 10 + 20_000

        val info = environment.newMethod(
            descriptor = "()Z",
            access = Opcodes.ACC_PRIVATE or Opcodes.ACC_SYNTHETIC or Opcodes.ACC_STATIC
        )
        info.visitor.also { mv ->
            val tryStart = Label()
            val catchStart = Label()
            mv.visitCode()
            mv.visitTryCatchBlock(tryStart, catchStart, catchStart, "java/lang/ClassNotFoundException")

            mv.visitLabel(tryStart)
            mv.visitLineNumber(lineNumberBase, tryStart)

            mv.visitLdcInsn(classname)      // String
            mv.visitInsn(Opcodes.ICONST_0)      // boolean false: argument `initialize`
            mv.visitLdcInsn(org.objectweb.asm.Type.getObjectType(environment.currentClass.name))
            mv.visitMethodInsn(
                Opcodes.INVOKEVIRTUAL, "java/lang/Class", "getClassLoader",
                "()Ljava/lang/ClassLoader;", false
            )                                   // ClassLoader
            mv.visitMethodInsn(
                Opcodes.INVOKESTATIC, "java/lang/Class", "forName",
                "(Ljava/lang/String;ZLjava/lang/ClassLoader;)Ljava/lang/Class;",
                false
            )
            mv.visitInsn(Opcodes.POP)
            mv.visitInsn(Opcodes.ICONST_1)  // boolean true
            mv.visitInsn(Opcodes.IRETURN)

            mv.visitLabel(catchStart)
            mv.visitLineNumber(lineNumberBase + 1, catchStart)
            mv.visitFrame(Opcodes.F_SAME1, -1, null, 1, arrayOf("java/lang/Object"))
            mv.visitInsn(Opcodes.POP)
            mv.visitInsn(Opcodes.ICONST_0)  // boolean false
            mv.visitInsn(Opcodes.IRETURN)

            mv.visitMaxs(3, 0)
            mv.visitEnd()
        }
        return Invocation(
            type = Invocation.Type.STATIC,
            owner = environment.currentClass.name,
            name = info.name,
            descriptor = "()Z",
            isInterface = false
        )
    }
}