package xland.gradle.fiij.v4.engine

import org.objectweb.asm.MethodVisitor
import xland.gradle.fiij.v4.MethodGenEnvironment

internal class MethodInfoImpl(
    override val name: String,
    override val visitor: MethodVisitor
) : MethodGenEnvironment.Info<MethodVisitor>