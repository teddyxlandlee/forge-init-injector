# Forge / NeoForge 初始化与事件 API 兼容矩阵

> 数据核对于 2026-12（MC 26.4 / Forge 67.x / NeoForge 26.x）。
> 目的：给 `forge-init-injector` 重写提供"目标环境"清单——每个环境需要生成的字节码
> （`@Mod` / `EventBusSubscriber` / `@SubscribeEvent` / 生命周期事件 / `enqueueWork` / mod bus 获取）差异。

## 0. 结论

- **Forge：3 档**（1.13–1.16.1、1.16.2–1.21.5、1.21.6+）。若还要支持 1.12.2 及更早，则多出 2 档，
  且和现有"生成 stub 类"的策略完全不同，建议单列。
- **NeoForge：3 档**（20.2–20.4、20.5–20.6、21.1+）。如果 `bus` 属性一律写死并容忍"未知元素被 JVM 忽略"，
  可压成 2 档，但不推荐。

## 1. FQCN 速查

| 简称 | 实际类 |
|---|---|
| `F.Mod` / `N.Mod` | `net.minecraftforge.fml.common.Mod` / `net.neoforged.fml.common.Mod` |
| `Mod.EVB` | `net.minecraftforge.fml.common.Mod$EventBusSubscriber`（Forge 始终是内部类） |
| `Mod.EVB`（Neo ≤20.4） | `net.neoforged.fml.common.Mod$EventBusSubscriber` |
| `N.EVB`（Neo ≥20.5） | `net.neoforged.fml.common.EventBusSubscriber`（顶层） |
| `Mod.EVB.Bus` | Forge：`FORGE` / `MOD`（EB7 起加 `BOTH`）；Neo：≤20.4 `FORGE/MOD`，≥20.5 `GAME/MOD` |
| `Dist` | `net.minecraftforge.api.distmarker.Dist` / `net.neoforged.api.distmarker.Dist`（`CLIENT` / `DEDICATED_SERVER`） |
| `Side` | `net.minecraftforge.fml.relauncher.Side`（仅 1.12.2 及以前） |

## 2. Forge 矩阵

| 档位 | MC | Forge | `@Mod` | 自动订阅注解 | `@SubscribeEvent` | Setup 事件（mod bus） | `enqueueWork` | 取 mod bus |
|---|---|---|---|---|---|---|---|---|
| **F0**（不支持） | ≤1.7.10 | ≤10.x | `cpw.mods.fml.common.Mod(modid=…)` | 无（`MinecraftForge.EVENT_BUS.register` + `@Mod.EventHandler`） | `cpw.mods.fml.common.eventhandler.SubscribeEvent` | 无 `*SetupEvent` | ✗ | 无 mod bus |
| **F1**（可选） | 1.8–1.12.2 | 11.x–14.23.5 | `net.minecraftforge.fml.common.Mod(modid=…)`，**没有 `value`** | `Mod.EVB(modid=…, value=Side[])` | `net.minecraftforge.fml.common.eventhandler.SubscribeEvent` | `net.minecraftforge.fml.common.event.FMLPreInitializationEvent` / `FMLInitializationEvent` / `FMLPostInitializationEvent` / `FMLServerStartingEvent`（`@Mod.EventHandler`，实例方法） | ✗ | 无 mod bus |
| **F2** | 1.13–1.16.1 | 25.x–32.x | `F.Mod(value)` | `Mod.EVB(modid, bus=MOD, value=Dist[])` | `net.minecraftforge.eventbus.api.SubscribeEvent`（eventbus 3–6） | `net.minecraftforge.fml.event.lifecycle.FML{Common,Client,DedicatedServer}SetupEvent` | **✗**（< 33.0.30） | `FMLJavaModLoadingContext.get().getModEventBus()` |
| **F3** | 1.16.2–1.21.5 | 33.0.30–55.1.18 | 同 F2 | 同 F2 | 同 F2（eventbus 6.2.x） | 同 F2 | ✓（`ParallelDispatchEvent`） | 同 F2；1.21.1 起 `get()` 弃用，可构造器注入 |
| **F4** | 1.21.6–26.4 | 56.x–67.x（**EventBus 7**） | 同 F2 | 仍是 `Mod.EVB`，`bus` 默认 `BOTH`（`FORGE/MOD/BOTH`） | `net.minecraftforge.eventbus.api.listener.SubscribeEvent`（旧包已删除） | 同 F2 | ✓ | `FMLJavaModLoadingContext.getModBusGroup()`；**`getModEventBus()` 已删除** |

关键边界（均已用发布 jar 核对）：

- `1.16.2-33.0.30` 起三个 Setup 事件才继承 `ParallelDispatchEvent`，此前（1.13.2、1.16.1）没有 `enqueueWork`。
- EventBus 7 从 `1.21.6-56.0.9`（`eventbus:7.0-beta.10`）开始；`1.21.5-55.1.18` 还是 `6.2.32`，`1.20.6-50.2.15` 是 `6.2.33`。
- EB7 的注解属性变化：`priority` 从 `EventPriority` 枚举变成 `byte`（配 `net.minecraftforge.eventbus.api.listener.Priority` 常量），
  `receiveCanceled` 变成 `alwaysCancelling`。当前的生成器不写这两个元素，因此只受"换包"影响。

## 3. NeoForge 矩阵

| 档位 | MC | NeoForge / FML | `@Mod` | 自动订阅注解 | `@SubscribeEvent` | Setup 事件 | 取 mod bus |
|---|---|---|---|---|---|---|---|
| **N1** | 1.20.2–1.20.4 | 20.2–20.4.253 / FML 2.0.x | `N.Mod(value)` | **内部类** `Mod.EVB(modid, bus=MOD)`，`Bus` 枚举 `FORGE/MOD` | `net.neoforged.bus.api.SubscribeEvent` | `net.neoforged.fml.event.lifecycle.FML{Common,Client,DedicatedServer}SetupEvent` | `FMLJavaModLoadingContext.get().getModEventBus()` |
| **N2** | 1.20.5–1.20.6 | 20.5–20.6.144 / FML 3.0.x | 同上；**20.6 起多出 `dist()`** | **顶层** `N.EVB(modid, bus=MOD)`，`Bus` 枚举 `GAME/MOD`，**默认 GAME（必须显式 MOD）** | 同 N1 | 同 N1 | 同 N1（20.6 起弃用） |
| **N3** | 1.21–1.21.5 | 21.0–21.5.101 / FML 4.0–7.0 | 同 N2 | 顶层；`bus` 自 21.1 起**弃用且被忽略**（按事件类型路由：`IModBusEvent` → mod bus，其余 → GAME bus） | 同 N1 | 同 N1 | **没有** `FMLJavaModLoadingContext`（21.0 移除）：构造器注入 `IEventBus` / `ModContainer` / `Dist` |
| **N4** | 1.21.8–26.4 | 21.8.57+/21.10+/26.x / FML 8.0–13.x | 同 N2 | 顶层，`bus` 元素**已删除**，只剩 `value()` + `modid()` | 同 N1 | 同 N1 | 构造器注入 |

关键边界：

- `bus` 元素时间线：20.2–20.4 有（`FORGE/MOD`）→ 20.5–20.6 有（`GAME/MOD`）→ 21.1–21.5 弃用且被忽略 → **21.6 beta / 21.8 stable 起删除**。
  因此 N1/N2 漏写 `bus=MOD` 会把 `FMLCommonSetupEvent` 绑到 GAME bus 上，不能省。
- `FMLJavaModLoadingContext`：20.2–20.6 可用；21.0 起整个类消失（FML 4.0 不再包含）。
- 1.21.6 / 1.21.7 / 1.21.9 只有 beta，没有 stable（Maven 元数据里没有对应非 beta 版本），
  所以 stable 的边界就是 21.5 → 21.8。
- NeoForge 的 `@SubscribeEvent` 从 20.2 到 26.4 始终是 `net.neoforged.bus.api.SubscribeEvent`。
- 元数据文件：≤20.4 `mods.toml`，20.5 起 `neoforge.mods.toml`（插件本身不生成元数据，仅影响使用方）。

## 4. 现有开关 → 新环境

| 现有开关 | 实际覆盖 | 缺口 |
|---|---|---|
| `supportNeo` | 是否写 `net.neoforged…Mod` | 不表达具体 NeoForge 档位 |
| `NeoForgeFlag.PRE_20_5` / `POST_20_5` | N1 vs N2 | 缺 N3（bus 忽略）、N4（bus 删除）；20.5 与 21.1+ 被合并 |
| `supportLegacyForgeLifecycle` | F2 的 `enqueueWork` 回退 | 缺 F1（1.12.2）、F4（EB7 的 `@SubscribeEvent` 换包） |

建议改成显式的环境集合，每个环境回答四件事：注解 FQCN、注解元素、事件 FQCN、是否 `enqueueWork`。

```kotlin
sealed interface TargetEnv {
    val modAnnotation: String                  // Lnet/.../Mod;
    val modElementName: String                 // "value" | "modid"
    fun autoSubscribeAnnotation(dist: Dist): String?   // 内部类 / 顶层 / 无
    fun subscribeEventAnnotations(): List<String>      // EB6 两个、EB7 一个、1.12 一个
    fun lifecycleEvent(dist: Dist): String
    val hasEnqueueWork: Boolean
    val modBusAccess: ModBusAccess             // FMLJavaModLoadingContext / BusGroup / 构造器注入 / none
}
```

推荐枚举：`FORGE_1_13__1_16_1`、`FORGE_1_16_2__1_21_5`、`FORGE_EVENTBUS7`（+ 可选 `FORGE_LEGACY_1_12`）、
`NEO_20_2__20_4`、`NEO_20_5__20_6`、`NEO_21_0__21_5`、`NEO_21_8_PLUS`。
默认允许多选（一份 jar 覆盖多档）；Forge 旧/新 `@SubscribeEvent` 仍可像现在这样"两个都写"，
这是现有实现里唯一值得保留的兼容技巧。

## 5. 环境描述（可直接做数据源）

```yaml
environments:
  FORGE_1_13__1_16_1:
    mc: "1.13 - 1.16.1"
    loader: "Forge 25.x - 32.x"
    mod_annotation: "Lnet/minecraftforge/fml/common/Mod;"
    mod_element: "value"
    auto_subscribe: "Lnet/minecraftforge/fml/common/Mod$EventBusSubscriber;"
    auto_subscribe_bus: "MOD"   # Lnet/minecraftforge/fml/common/Mod$EventBusSubscriber$Bus;
    subscribe_event: ["Lnet/minecraftforge/eventbus/api/SubscribeEvent;"]
    lifecycle: &forge_lifecycle
      common: "net/minecraftforge/fml/event/lifecycle/FMLCommonSetupEvent"
      client: "net/minecraftforge/fml/event/lifecycle/FMLClientSetupEvent"
      server: "net/minecraftforge/fml/event/lifecycle/FMLDedicatedServerSetupEvent"
    enqueue_work: false
    mod_bus: "FMLJavaModLoadingContext.get().getModEventBus()"

  FORGE_1_16_2__1_21_5:
    mc: "1.16.2 - 1.21.5"
    loader: "Forge 33.0.30 - 55.x"
    mod_annotation: "Lnet/minecraftforge/fml/common/Mod;"
    mod_element: "value"
    auto_subscribe: "Lnet/minecraftforge/fml/common/Mod$EventBusSubscriber;"
    auto_subscribe_bus: "MOD"
    subscribe_event: ["Lnet/minecraftforge/eventbus/api/SubscribeEvent;"]
    lifecycle: *forge_lifecycle   # 同 FORGE_1_13__1_16_1
    enqueue_work: true
    mod_bus: "FMLJavaModLoadingContext.get().getModEventBus()"

  FORGE_EVENTBUS7:
    mc: "1.21.6 - 26.4"
    loader: "Forge 56.x - 67.x"
    mod_annotation: "Lnet/minecraftforge/fml/common/Mod;"
    mod_element: "value"
    auto_subscribe: "Lnet/minecraftforge/fml/common/Mod$EventBusSubscriber;"
    auto_subscribe_bus: "MOD"   # 枚举多了 BOTH
    subscribe_event: ["Lnet/minecraftforge/eventbus/api/listener/SubscribeEvent;"]
    lifecycle: *forge_lifecycle
    enqueue_work: true
    mod_bus: "FMLJavaModLoadingContext.getModBusGroup()"

  NEO_20_2__20_4:
    mc: "1.20.2 - 1.20.4"
    loader: "NeoForge 20.2 - 20.4.x / FML 2.0.x"
    mod_annotation: "Lnet/neoforged/fml/common/Mod;"
    mod_element: "value"
    auto_subscribe: "Lnet/neoforged/fml/common/Mod$EventBusSubscriber;"
    auto_subscribe_bus: "MOD"   # Bus: FORGE / MOD
    subscribe_event: ["Lnet/neoforged/bus/api/SubscribeEvent;"]
    lifecycle: &neo_lifecycle
      common: "net/neoforged/fml/event/lifecycle/FMLCommonSetupEvent"
      client: "net/neoforged/fml/event/lifecycle/FMLClientSetupEvent"
      server: "net/neoforged/fml/event/lifecycle/FMLDedicatedServerSetupEvent"
    mod_bus: "FMLJavaModLoadingContext.get().getModEventBus()"

  NEO_20_5__20_6:
    mc: "1.20.5 - 1.20.6"
    loader: "NeoForge 20.5 - 20.6.x / FML 3.0.x"
    mod_annotation: "Lnet/neoforged/fml/common/Mod;"
    mod_element: "value"        # 20.6 起还有 dist()
    auto_subscribe: "Lnet/neoforged/fml/common/EventBusSubscriber;"
    auto_subscribe_bus: "MOD"   # Bus: GAME / MOD，默认 GAME
    subscribe_event: ["Lnet/neoforged/bus/api/SubscribeEvent;"]
    lifecycle: *neo_lifecycle
    mod_bus: "FMLJavaModLoadingContext.get().getModEventBus()"

  NEO_21_0__21_5:
    mc: "1.21 - 1.21.5"
    loader: "NeoForge 21.0 - 21.5.x / FML 4.0 - 7.0"
    mod_annotation: "Lnet/neoforged/fml/common/Mod;"
    mod_element: "value"
    auto_subscribe: "Lnet/neoforged/fml/common/EventBusSubscriber;"
    auto_subscribe_bus: null    # 21.1 起被忽略，按事件类型自动路由，不要写
    subscribe_event: ["Lnet/neoforged/bus/api/SubscribeEvent;"]
    lifecycle: *neo_lifecycle
    mod_bus: "constructor: IEventBus / ModContainer / Dist"

  NEO_21_8_PLUS:
    mc: "1.21.8 - 26.4"
    loader: "NeoForge 21.8+ / 26.x，FML 8.0 - 13.x"
    mod_annotation: "Lnet/neoforged/fml/common/Mod;"
    mod_element: "value"
    auto_subscribe: "Lnet/neoforged/fml/common/EventBusSubscriber;"
    auto_subscribe_bus: null    # bus 元素已删除，只剩 value() + modid()
    subscribe_event: ["Lnet/neoforged/bus/api/SubscribeEvent;"]
    lifecycle: *neo_lifecycle
    mod_bus: "constructor: IEventBus / ModContainer / Dist"
```

## 6. 生成策略要点

1. **Forge 旧/新 `@SubscribeEvent` 同时写**：EB6 上 `api.listener.SubscribeEvent` 不存在会被 JVM 忽略；
   EB7 上 `api.SubscribeEvent` 不存在同样被忽略。这是跨 eventbus 版本最简单的手段。
2. **NeoForge `bus` 元素**：N1/N2 必须写 `bus=MOD`；N3/N4 不要写（N4 已删除，写了虽然运行时无害，
   但注解处理器/IDE 会报错）。
3. **`@Mod` 元素名**：F1 用 `modid`（无默认值，写错 mod 直接加载失败），F2+ 用 `value`。
4. **`enqueueWork` 回退**：仅 F2 需要 `try/catch(NoSuchMethodError)` 同步回退；注意符号调用抛的是
   `NoSuchMethodError`，不是 `NoSuchMethodException`。
5. **mod bus 获取**：`registerStackTopToModBus` 的 owner 目前硬编码为 Forge 的
   `FMLJavaModLoadingContext`，NeoForge 档位下会调错类；EB7 下 `getModEventBus()` 不存在，
   必须换 `getModBusGroup()` 或构造器注入。

## 7. 验证方法与来源

核对方式：对发布构件做 `javap` / jar 列表检查（数据核对时的临时缓存已删除），并结合官方源码分支。

- Forge 文档（1.21.x）：<https://docs.minecraftforge.net/en/latest/concepts/events/>
- Forge `Mod.java`（26.4，`Bus.BOTH`、`getModBusGroup()`）：<https://github.com/MinecraftForge/MinecraftForge/blob/26.4/javafmllanguage/src/main/java/net/minecraftforge/fml/common/Mod.java>
- Forge 1.21.10 `FMLJavaModLoadingContext`（只有 `getModBusGroup()` + 弃用的 `get()`）：
  <https://github.com/MinecraftForge/MinecraftForge/blob/1.21.10/javafmllanguage/src/main/java/net/minecraftforge/fml/javafmlmod/FMLJavaModLoadingContext.java>
- NeoForge 20.6 顶层注解（默认 `GAME`、`Bus.MOD`）：
  <https://github.com/neoforged/FancyModLoader/blob/1.20.6/loader/src/main/java/net/neoforged/fml/common/EventBusSubscriber.java>
- NeoForge 1.21.1（`bus` 弃用且忽略）：
  <https://github.com/neoforged/FancyModLoader/blob/1.21.1/loader/src/main/java/net/neoforged/fml/common/EventBusSubscriber.java>
- NeoForge 1.21.8（`bus` 删除）：
  <https://github.com/neoforged/FancyModLoader/blob/1.21.8/loader/src/main/java/net/neoforged/fml/common/EventBusSubscriber.java>
- NeoForge 21.0 发布说明（移除 `FMLJavaModLoadingContext#get`）：
  <https://neoforged.net/news/21.0release/>
- EventBus 版本：<https://maven.minecraftforge.net/net/minecraftforge/eventbus/maven-metadata.xml>
- NeoForge 版本：<https://maven.neoforged.net/releases/net/neoforged/neoforge/maven-metadata.xml>
- MC 26.x 年份版本号：<https://docs.neoforged.net/docs/gettingstarted/versioning/>

具体核对过的构件：

| 构件 | 结论 |
|---|---|
| `eventbus:3.0.5` / `6.2.33` | `net.minecraftforge.eventbus.api.SubscribeEvent`（`priority: EventPriority`，`receiveCanceled`） |
| `eventbus:7.0.7` | `net.minecraftforge.eventbus.api.listener.SubscribeEvent`（`priority: byte`，`alwaysCancelling`），旧包已无 `SubscribeEvent` |
| Forge `1.13.2-25.0.219` universal | setup 事件不继承 `ParallelDispatchEvent`；`FMLJavaModLoadingContext` 存在 |
| Forge `1.16.1-32.0.108` universal | 同上，三个 setup 事件均无 `enqueueWork` |
| Forge `1.16.2-33.0.30` universal | 三个 setup 事件继承 `ParallelDispatchEvent`，有 `enqueueWork(Runnable)` |
| Forge userdev `1.20.6-50.2.15` / `1.21.5-55.1.18` / `1.21.6-56.0.9` | eventbus `6.2.33` / `6.2.32` / `7.0-beta.10` |
| FML loader `2.0.16` | 内部类 `Mod$EventBusSubscriber`，`Bus` = `FORGE/MOD`，有 `FMLJavaModLoadingContext` |
| FML loader `3.0.45`（Neo 20.6） | 顶层 `EventBusSubscriber`，`Bus` = `GAME/MOD`，`@Mod` 多 `dist()` |
| FML loader `4.0.45`（Neo 21.1） | `bus` 已弃用；`javafmlmod` 已移除 |
| FML loader `8.0.14` / `9.0.19`（Neo 21.6 beta / 21.8） | `bus` 元素删除，只剩 `value()` + `modid()` |
| NeoForge `21.4.161` / `21.8.57` / `21.11.48` / `26.1.2.130` | FML `6.0.18` / `9.0.18` / `10.0.36` / `11.0.15` |
