package xland.gradle.fiij.v4

import kotlin.enums.EnumEntries
import kotlin.enums.enumEntries
import org.objectweb.asm.Type as AsmType

/*
 * Supports Forge 1.13+ (FML 25.x) and NeoForge 1.20.2+ (FML 2.0.x)
 * Legacy Forge (1.12.2, ...) are not planned.
 */
internal sealed interface TargetEnvironment : java.io.Serializable {
    /**
     * ```kotlin
     * annotation class Mod(val value: String)
     * ```
     */
    val modAnnotationType: AsmType

    /**
     * ```kotlin
     * annotation class EVB(val modid: String, val bus?: Bus = Bus.MOD)
     * ```
     */
    val busSubscriberAnnotationType: AsmType

    /** If [busType] is `null`, then `EVB.bus` will not exist. */
    val busType: AsmType?

    val subscribeEventAnnotationType: AsmType

    interface SetupEvents {
        val common: AsmType
        val client: AsmType
        val server: AsmType

        enum class Side(internal val identifier: String) {
            COMMON("common"),
            CLIENT("client"),
            SERVER("server"),
            ;

            internal fun transitMethodName(ordinal: UInt): String =
                buildString {
                    append(identifier)
                    append('$')
                    append(ordinal)
                }
        }

        fun bySide(side: Side) = when (side) {
            Side.COMMON -> common
            Side.CLIENT -> client
            Side.SERVER -> server
        }
    }

    val setupEvents: SetupEvents

    /**
     * ```kotlin
     * class SetupEvent {
     *     fun enqueueWork(runnable: Runnable): CompletableFuture<*>
     * }
     * ```
     */
    val canEnqueueWork: Boolean get() = true

    enum class Forge(
        override val id: String,
        override val aliases: Collection<String>,
    ) : TargetEnvironment, Identifiable {
        F2("forge_113", listOf("f_113", "f_113_1161")),
        F3("forge_1162", listOf("f_1162", "f_1162_1215")),
        F4("forge_1216", listOf("f_1216")),
        ;

        override val modAnnotationType: AsmType = AsmType.getObjectType("net/minecraftforge/fml/common/Mod")
        override val setupEvents: SetupEvents = SetupEventsImpl("net/minecraftforge/fml/event/lifecycle/")
        override val busSubscriberAnnotationType: AsmType =
            AsmType.getObjectType("net/minecraftforge/fml/common/Mod\$EventBusSubscriber")
        override val busType: AsmType =
            AsmType.getObjectType("net/minecraftforge/fml/common/Mod\$EventBusSubscriber\$Bus")

        override val canEnqueueWork: Boolean get() = this > F2

        override val subscribeEventAnnotationType: AsmType
            get() = AsmType.getObjectType(
                when {
                    this <= F3 -> "net/minecraftforge/eventbus/api/SubscribeEvent"
                    else -> "net/minecraftforge/eventbus/api/listener/SubscribeEvent"
                }
            )
    }

    enum class Neo(
        override val id: String,
        override val aliases: Collection<String>,
    ) : TargetEnvironment, Identifiable {
        N1("neo_1202", listOf("n_1202", "n_1202_1204")),
        N2("neo_1205", listOf("n_1205", "n_1205_1206")),
        N3("neo_121", listOf("n_121")),
        ;

        override val modAnnotationType: AsmType = AsmType.getObjectType("net/neoforged/fml/common/Mod")
        override val setupEvents: SetupEvents = SetupEventsImpl("net/neoforged/fml/event/lifecycle/")
        override val busSubscriberAnnotationType: AsmType
            get() = AsmType.getObjectType(
                when {
                    this <= N1 -> "net/neoforged/fml/common/Mod\$EventBusSubscriber"
                    else -> "net/neoforged/fml/common/EventBusSubscriber"
                }
            )
        override val busType: AsmType?
            get() = when (this) {
                N1 -> AsmType.getObjectType("net/neoforged/fml/common/Mod\$EventBusSubscriber\$Bus")
                N2 -> AsmType.getObjectType("net/neoforged/fml/common/EventBusSubscriber\$Bus")
                else -> null
            }
        override val subscribeEventAnnotationType: AsmType =
            AsmType.getObjectType("net/neoforged/bus/api/SubscribeEvent")
    }
}

private const val EVENT_NAME_COMMON = "FMLCommonSetupEvent"
private const val EVENT_NAME_CLIENT = "FMLClientSetupEvent"
private const val EVENT_NAME_SERVER = "FMLDedicatedServerSetupEvent"

private class SetupEventsImpl(packageName: String) : TargetEnvironment.SetupEvents {
    override val common: AsmType
    override val client: AsmType
    override val server: AsmType

    init {
        val canonicalPackageName = packageName.replace('.', '/').let {
            if (it.endsWith('/')) it else "$it/"
        }
        common = AsmType.getObjectType(canonicalPackageName + EVENT_NAME_COMMON)
        client = AsmType.getObjectType(canonicalPackageName + EVENT_NAME_CLIENT)
        server = AsmType.getObjectType(canonicalPackageName + EVENT_NAME_SERVER)
    }
}

private interface Identifiable {
    val id: String
    val aliases: Collection<String>
}

private inline fun <reified E> findEntry(s: String): E? where E : Enum<E>, E : Identifiable {
    val s = s.lowercase()
    return enumEntries<E>().find {
        s == it.id || s in it.aliases
    }
}

private fun findForge(s: String): TargetEnvironment.Forge? = findEntry(s)
private fun findNeo(s: String): TargetEnvironment.Neo? = findEntry(s)

private fun find(s: String): TargetEnvironment? {
    val s = s.lowercase()
    return findForge(s) ?: findNeo(s)
}

sealed interface TargetEnvironmentSpec<T : TargetEnvironmentSpec<T>> : java.io.Serializable, Comparable<T> {
    sealed interface Forge : TargetEnvironmentSpec<Forge>
    sealed interface Neo : TargetEnvironmentSpec<Neo>

    companion object {
        @JvmStatic
        fun ofForge(s: String): Forge = ForgeSpecImpl(findForge(s) ?: raiseBadArgument(s, ::allForge))

        @JvmStatic
        fun ofNeo(s: String): Neo = NeoSpecImpl(findNeo(s) ?: raiseBadArgument(s, ::allNeo))

        @JvmStatic
        fun of(s: String): TargetEnvironmentSpec<*> = when (val found = find(s)) {
            is TargetEnvironment.Forge -> ForgeSpecImpl(found)
            is TargetEnvironment.Neo -> NeoSpecImpl(found)
            null -> raiseBadArgument(s, ::all)
        }

        @JvmStatic
        fun allForge(): Collection<Forge> = TargetEnvironment.Forge.entries.map(::ForgeSpecImpl)

        @JvmStatic
        fun allNeo(): Collection<Neo> = TargetEnvironment.Neo.entries.map(::NeoSpecImpl)

        @JvmStatic
        fun all(): Collection<TargetEnvironmentSpec<*>> = allForge() + allNeo()

        private inline fun raiseBadArgument(
            s: String,
            fullListSupplier: () -> Collection<TargetEnvironmentSpec<*>>
        ): Nothing {
            throw IllegalArgumentException("Spec not found: $s. Available specs are: ${fullListSupplier()}")
        }

        // Known specs
        /**
         * `forge_113`, aka `f_113`, `f_113_1161`.
         */
        val forge113: Forge = ForgeSpecImpl(TargetEnvironment.Forge.F2)

        /**
         * `forge_1162`, aka `f_1162`, `f_1162_1215`.
         *
         * Since this version, `enqueueWork` is supported.
         */
        val forge1162: Forge = ForgeSpecImpl(TargetEnvironment.Forge.F3)

        /**
         * `forge_1216`, aka `f_1216`.
         */
        val forge1216: Forge = ForgeSpecImpl(TargetEnvironment.Forge.F4)

        /**
         * `neo_1202`, aka `n_1202`, `n_1202_1204`.
         */
        val neo1202: Neo = NeoSpecImpl(TargetEnvironment.Neo.N1)

        /**
         * `neo_1205`, aka `n_1205`, `n_1205_1206`.
         *
         * Since this version, `mods.toml` should be replaced with `neoforge.mods.toml`.
         */
        val neo1205: Neo = NeoSpecImpl(TargetEnvironment.Neo.N2)

        /**
         * `neo_121`, aka `n_121`.
         *
         * Since this version, the `bus` property of `@EventBusSubscriber` is obsolete.
         */
        val neo121: Neo = NeoSpecImpl(TargetEnvironment.Neo.N3)

        val forgeLatest: Forge get() = ForgeSpecImpl(TargetEnvironment.Forge.entries.last())
        val neoLatest: Neo get() = NeoSpecImpl(TargetEnvironment.Neo.entries.last())
    }

    operator fun rangeTo(other: T): Collection<T>
}

private data class ForgeSpecImpl(val env: TargetEnvironment.Forge) : TargetEnvironmentSpec.Forge {
    override fun compareTo(other: TargetEnvironmentSpec.Forge): Int = when (other) {
        is ForgeSpecImpl -> env compareTo other.env
    }

    override fun toString(): String = env.id

    override fun rangeTo(other: TargetEnvironmentSpec.Forge): Collection<TargetEnvironmentSpec.Forge> = when (other) {
        is ForgeSpecImpl -> enumRange(env, other.env).map(::ForgeSpecImpl)
    }
}

private data class NeoSpecImpl(val env: TargetEnvironment.Neo) : TargetEnvironmentSpec.Neo {
    override fun compareTo(other: TargetEnvironmentSpec.Neo): Int = when (other) {
        is NeoSpecImpl -> env compareTo other.env
    }

    override fun toString(): String = env.id

    override fun rangeTo(other: TargetEnvironmentSpec.Neo): Collection<TargetEnvironmentSpec.Neo> = when (other) {
        is NeoSpecImpl -> enumRange(env, other.env).map(::NeoSpecImpl)
    }
}

private inline fun <reified E : Enum<E>> enumRange(e1: E, e2: E): Collection<E> = enumRange(e1, e2, enumEntries())

private fun <E : Enum<E>> enumRange(e1: E, e2: E, entries: EnumEntries<E>): Collection<E> = if (e1 <= e2) {
    entries.subList(e1.ordinal, e2.ordinal + 1)
} else {
    emptyList()
}

internal fun TargetEnvironmentSpec<*>.unwrap(): TargetEnvironment = when (this) {
    is ForgeSpecImpl -> env
    is NeoSpecImpl -> env
}
