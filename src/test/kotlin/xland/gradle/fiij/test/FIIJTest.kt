package xland.gradle.fiij.test

import org.gradle.api.Project
import org.gradle.kotlin.dsl.getByType
import org.objectweb.asm.Opcodes
import xland.gradle.fiij.v4.ForgeInitInjectorExtension
import xland.gradle.fiij.v4.Invocation
import xland.gradle.fiij.v4.InvocationFactory
import xland.gradle.fiij.v4.TargetEnvironmentSpec

/*
*   class WhitelistRegistryEvent {
*       private val charList: MutableSet<Char> = DEFAULT_WHITELIST.toMutableSet()
*       fun add(c: Char) { charList.add(c) }
*       fun add(vararg cs: Char) { cs.forEach(charList::add) }
*       internal fun charList() : Set<Char> = charList
*   }
*/
const val eeeModRegisterEvent = "wiki/mcbbs/mod/eee/WhitelistRegistryEvent"

@Suppress("UNUSED")
fun test(project : Project) {
    project.extensions.getByType<ForgeInitInjectorExtension>().apply {
        stubPackage.set("zoPv8jPeccZmnCvTz8ySu")
        modId.set("examplemod")
        clientEntrypoint("net/example/examplemod/ExampleModMain", name = "initClient")
        clientEntrypoint("net/example/examplemod/LanguageUtils")    // yes, we can have multiple entrypoints
        mainEntrypoint("net/example/examplemod/ExampleModMain")
        serverEntrypoint("net/example/examplemod/ExampleModServerSupport")
        targetEnvironments(TargetEnvironmentSpec.forge1162..TargetEnvironmentSpec.forgeLatest)
        targetAllNeo()

        initConditionalHook(
            predicateFactory = InvocationFactory.ofClassLoaded("nbUpkb7X46Ku84WG7i3OT.a"),
            hookFactory = { env ->
                val newClass = env.newClass(Opcodes.ACC_SUPER)
                // TODO: register a custom class to bus
                val newMethod = env.newMethod("()V", Opcodes.ACC_PRIVATE or Opcodes.ACC_STATIC)

                Invocation(Invocation.Type.STATIC, env.currentClass.name, newMethod.name, "()V", false)
            }
        )
    }
}