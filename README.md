# NoXray

一个面向 Minecraft **1.8 ~ 最新版**的服务端反矿透插件，同时支持 **Folia** 的区域化多线程。

未露出的矿物只会在客户端显示为替换方块（主世界 → 石头，下界 → 地狱岩）；只要矿物任意一面接触空气、水、岩浆、玻璃等可透视方块，就会恢复显示真实矿物。服务端实际方块始终不变。

## 特性

- **服务端不改方块**：挖矿、掉落、统计、红石等逻辑完全不受影响。
- **按环境/高度替换**：主世界 Y≥0 → `STONE`，主世界 Y<0 → `DEEPSLATE`；下界 → `NETHERRACK`，末地默认不处理。1.16 及以下没有深板岩，自动回退为石头。
- **64×64×64 可视范围**：玩家只能看到自身周围边长 64 的立方体内的矿物；范围外即使矿物已经露出，也会被替换成石头/深板岩/地狱岩。
- **露出即显示**：立方体内六面都被遮住才隐藏；挖开相邻方块后立即恢复显示。
- **覆盖 1.8+**：同一份 jar 使用 Java 8 字节码；1.13+ 自动使用 `BlockData`，1.8~1.12 使用 `Material + data`。
- **Folia 兼容**：区块扫描在区块所属区域线程执行，方块发送在玩家实体线程执行，不跨区域访问。
- **Paper/Folia 批量发送**：存在 `sendMultiBlockChange` 时，一个区块的假方块合并成一个数据包；旧服务端自动退化为逐个发送。
- **客户端区块钩子**：检测 Paper/Folia 的 `PlayerChunkLoadEvent`，玩家每次收到区块后补发假方块，避免客户端重新加载区块时短暂透视。
- **区块扫描缓存**：每个区块只完整扫描一次，之后只做矿物坐标遍历；方块变化时增量维护。
- **可调性能**：发送半径、每 tick 处理区块数、周期校准间隔均可配置。
- **调试命令**：`/noxray scan` 可强制重扫并统计一个区块。

## 兼容性

| 服务端 | 状态 | 说明 |
| --- | --- | --- |
| Spigot / Bukkit 1.8 ~ 1.12 | 支持 | 使用 `sendBlockChange(Location, Material, byte)` |
| Spigot / Paper 1.13+ | 支持 | 使用 `BlockData`；Paper 支持批量 |
| Paper 1.20+ | 支持 | 优先使用 `PlayerChunkLoadEvent` + 批量发送 |
| Folia 1.19+ / 26.x | 支持 | 全部调度走区域/实体调度器 |

> 插件编译目标是 Java 8，因此 1.8 服务端可以直接加载；高版本服务端也能加载 Java 8 字节码。

### 实测环境

- **Paper 1.8.8 / Java 8**：插件加载、区块扫描、未露出钻石矿 → `STONE:0`、露出后 → `DIAMOND_ORE:0` 均通过；1.8 没有负高度，深板岩规则自动不生效。
- **Paper 1.20.6 / Java 21**：批量 `sendMultiBlockChange`、未露出/露出切换、Y<0 深板岩替换均通过；64 格视距过滤和“下界仅远古残骸”配置已加入。
- **Folia 26.3 / Java 25**：插件加载、区域线程扫描、`RegionScheduler` / `GlobalRegionScheduler` / `EntityScheduler` 调度路径均通过。

## 安装

1. 将 `NoXray-1.1.0.jar` 放入服务端 `plugins/`。
2. 启动服务器，生成 `plugins/NoXray/config.yml`。
3. 按需修改配置后执行 `/noxray reload`，或重启服务器。

## 命令与权限

| 命令 | 说明 |
| --- | --- |
| `/noxray info` | 查看运行状态、缓存与统计 |
| `/noxray reload` | 重载 `config.yml`，清空缓存并刷新在线玩家 |
| `/noxray refresh [玩家]` | 立即重新校准客户端方块 |
| `/noxray scan [世界] [区块X 区块Z]` | 强制重扫一个区块并输出矿物数量/耗时 |

| 权限 | 默认 | 说明 |
| --- | --- | --- |
| `noxray.admin` | OP | 使用 `/noxray` 命令 |
| `noxray.bypass` | 否 | 该玩家看到的矿物不会被隐藏（管理员调试/透视用） |

## 配置说明

```yaml
enabled: true

# 留空 [] = 所有世界
worlds: []

# 兜底发送半径（区块）。Paper/Folia 的玩家区块事件会覆盖完整客户端视距；
# 1.8~1.12 没有该事件，若要覆盖更大视距，请把此值调到接近客户端视距。
send-radius-chunks: 3

# 周期校准间隔（tick），0 = 关闭
refresh-interval-ticks: 600

# 玩家加入/传送后的第一次发送延迟
join-delay-ticks: 20
teleport-delay-ticks: 20

# 收到玩家区块事件后延迟多少 tick 补发
chunk-send-delay-ticks: 2

# 每 tick 最多处理多少个区块任务
chunks-per-tick: 2

# 方块变化时向周围多少格同步
update-radius-blocks: 128

# 玩家可见矿物立方体边长；0 = 不限制
ore-view-cube: 64

# 下界只让远古残骸生效
nether-only-ancient-debris: true

debug: false

# 主世界 Y 低于此值时使用 replace.overworld-deepslate
deepslate-below-y: 0

materials:
  overworld:
    - COAL_ORE
    - DEEPSLATE_COAL_ORE
    # ...
  nether:
    - ANCIENT_DEBRIS
  end: []

replace:
  overworld: STONE
  overworld-deepslate: DEEPSLATE
  nether: NETHERRACK
  end: STONE
```

`deepslate-below-y: 0` 表示主世界 **Y < 0**（即 Y=-1、-2……）的未露出矿物替换为深板岩。1.17 以下的服务器没有深板岩，会自动使用 `replace.overworld` 的石头。

`ore-view-cube: 64` 表示玩家只能看到以自身为中心、约 64×64×64 格范围内的矿物；范围外就算是洞穴里已经露出的矿物也会被隐藏。玩家跨区块时插件会刷新这个范围，周期任务也会校准。

`nether-only-ancient-debris: true` 会强制下界只保留 `ANCIENT_DEBRIS`；即使 `materials.nether` 里还写了石英矿或下界金矿，也不会隐藏它们。1.16 以下没有远古残骸时，下界不会隐藏任何矿物。

旧版本不认识的材料名（例如 1.8 的 `DEEPSLATE_DIAMOND_ORE`）会被自动忽略，因此配置可以跨版本共用。

## 工作原理

1. 玩家加入、传送，或客户端收到区块时，插件在对应区块的区域线程读取该区块的矿物坐标（首次会扫描并缓存）。
2. 对每个矿物检查六个相邻方块：只要有一面是空气/水/岩浆/透明方块，就认为它“露出”，保持真实矿物；否则发送替换方块的客户端数据。主世界按 Y 坐标选择石头或深板岩。
3. 玩家破坏/放置方块后，延迟 1 tick 读取最终状态，只更新被改变方块自身及其六个相邻矿物。
4. 爆炸会移除大量方块，插件会对受影响区块做一次完整校准。
5. 周期任务会重新校准玩家附近的区块，修复客户端重新加载区块、爆炸/活塞等造成的客户端状态偏差。

### 为什么不用直接改服务端方块？

直接替换服务端方块会破坏掉落、任务、统计、红石、矿物生成和存档。NoXray 只修改每个玩家客户端收到的方块数据，因此服务端世界始终是真实的。

## 性能建议

- Paper/Folia 会使用批量方块包，49 个区块的假方块通常只需要几十个数据包。
- 1.8 ~ 1.12 没有批量 API，每个假方块都是一个数据包。若要覆盖完整客户端视距，需要把 `send-radius-chunks` 设为接近视距（例如 6~8），这会增加进服/传送时的数据包量；可以减小 `chunks-per-tick`（让扫描任务更分散）或增大 `refresh-interval-ticks`（降低周期校准频率）。
- `send-radius-chunks` 越大，进服/传送后的第一次扫描越重；Paper/Folia 的玩家区块事件会按客户端实际视距处理，因此该值主要影响 1.8~1.12 和周期校准范围。
- 如果服务器玩家很多，建议 `refresh-interval-ticks: 600` 或更高；1.8 ~ 1.12 没有批量包，可以再调高到 1200 左右。玩家区块事件已经能覆盖大部分客户端重载场景。

## 注意事项

- 本插件只改变客户端显示，**不会阻止**玩家用其他方式（例如服务端地图、日志、Mod）获取真实矿物信息。
- 客户端重新加载区块后，假方块会丢失；Paper/Folia 通过 `PlayerChunkLoadEvent` 及时补发，旧服务端依赖周期校准，因此可能会有很短的时间窗口。
- `/setblock`、WorldEdit/FAWE 等不经过 Bukkit 方块事件的变化不会实时更新缓存；执行 `/noxray reload` 或让区块重新加载即可。玩家正常挖掘/放置会实时维护。
- 修改 `materials` 后，已经加载到客户端的区块不会自动重新发送所有方块；`/noxray reload` 会清空服务端缓存并重新扫描，但要让旧假方块完全消失，建议让在线玩家重新进服或重新加载区块。
- 卸载插件或关闭反矿透后，已经发送的假方块会保留到客户端重新加载区块/重新进服；建议在维护窗口操作。
- 1.8 服务端使用系统默认编码读取 `config.yml`，如果控制台出现 `Default system encoding may have misread config.yml` 警告，只是中文注释被按 GBK 显示；配置键值和材料名都是 ASCII，可以正常加载。若想完全消除警告，可把注释改为英文或给服务端加 `-Dfile.encoding=UTF-8`。
- 请勿把 `noxray.bypass` 给普通玩家。

## 构建

```bash
mvn -DskipTests package
```

产物：`target/NoXray-1.1.0.jar`。

本项目使用 Spigot API 1.16.5 编译，但只直接调用 1.8 就存在的接口；`BlockData`、Folia 调度器、Paper 玩家区块事件、1.17+ 世界高度均通过运行时探测或独立适配类加载。

## 许可证

本项目使用 GPL-3.0 许可证，详见 [LICENSE](LICENSE)。

## 目录结构

```text
src/main/java/com/says/noxray/
  NoXrayPlugin.java          插件入口、Paper 区块事件动态注册
  command/                   管理命令
  compat/                    版本/平台适配（BlockData、批量包、Folia 调度）
  config/                    配置解析
  engine/                    区块缓存、露出判定、发送引擎
  listener/                  Bukkit 事件监听
```
