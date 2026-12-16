# 寻路系统（Pathfinding）

JuiceAddons 的客户端寻路模块：

- **D* Lite** 增量搜索
- **Theta\*** 任意角平滑
- **Road Guidance**：优先平整开阔区域/大路
- **Clearance Field**：避墙、避免狭窄通道
- 支持半砖、楼梯、跳跃提升（Jump Boost）
- 不把粘液块当作可站立地面
- 对未加载区块给出“前沿实线 + 虚线估计”
- 提供公共 API，供其他模块直接调用
- 附带 DEBUG 模块 `PathFinding` 和 `/ja path` 指令
- 附带 DEBUG 模块 `AutoWalk` 和 `/ja walk` 指令，沿已知路径自动行走

> 寻路本身只负责**计算与渲染路径**；自动行走由独立的 `AutoWalk` 模块通过公共 API 实现，也可以由其他模块基于 `PathResult.waypoints()` 自行实现。

---

## 目录

1. [包结构](#1-包结构)
2. [公共 API 快速开始](#2-公共-api-快速开始)
3. [PathResult 与 PathStatus](#3-pathresult-与-pathstatus)
4. [PathSettings 参数](#4-pathsettings-参数)
5. [在自己的模块中集成](#5-在自己的模块中集成)
6. [算法说明](#6-算法说明)
7. [未加载区块](#7-未加载区块)
8. [DEBUG 模块 PathFinding](#8-debug-模块-pathfinding)
9. [自动行走 AutoWalk](#9-自动行走-autowalk)
10. [限制与注意事项](#10-限制与注意事项)
11. [常见问题](#11-常见问题)
12. [文件索引](#12-文件索引)

---

## 1. 包结构

```text
src/main/java/cn/xiaozhou233/juiceaddons/pathfinding/
├── Pathfinding.java      # 公共 API 门面
├── PathRequest.java      # 增量路径请求
├── PathResult.java       # 路径结果
├── PathStatus.java       # 公共状态枚举
├── PathSettings.java     # 搜索参数 / builder
├── PathGraph.java        # 图接口
├── BlockPathGraph.java   # Minecraft 方块图
├── DStarLite.java        # D* Lite 搜索
├── ThetaSmoother.java    # Theta* 平滑
├── PathPlanner.java      # 搜索会话 / 渲染数据 / 模块单例
└── PathEvents.java       # 全局 chunk/level 事件版本
```

模块：

```text
src/main/java/cn/xiaozhou233/juiceaddons/module/modules/debug/PathFinding.java
src/main/java/cn/xiaozhou233/juiceaddons/module/modules/debug/AutoWalk.java
```

---

## 2. 公共 API 快速开始

所有 API 必须在**客户端线程**调用。

### 2.1 一次性获取

适合短距离、可以接受短暂阻塞的调用：

```java
import cn.xiaozhou233.juiceaddons.pathfinding.PathResult;
import cn.xiaozhou233.juiceaddons.pathfinding.Pathfinding;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

PathResult result = Pathfinding.findPath(new BlockPos(100, 70, 100));

if (result.isComplete()) {
    for (Vec3 point : result.waypoints()) {
        // 已知路径点
    }
}
```

`findPath` 默认最多使用 **10 ms**。如果路径较长，状态可能仍是 `SEARCHING`；此时应改用增量请求。

### 2.2 增量请求（推荐）

适合在其他模块的 `tick()` 中持续更新：

```java
import cn.xiaozhou233.juiceaddons.pathfinding.PathRequest;
import cn.xiaozhou233.juiceaddons.pathfinding.PathResult;
import cn.xiaozhou233.juiceaddons.pathfinding.PathStatus;
import cn.xiaozhou233.juiceaddons.pathfinding.Pathfinding;

private PathRequest pathRequest;

@Override
public void tick() {
    if (pathRequest == null) {
        pathRequest = Pathfinding.request(goalPos);
    }

    PathResult result = pathRequest.tick();

    if (result.hasPath()) {
        // result.waypoints()      已知路径
        // result.unknownSegment() 未加载区块的虚线估计段
    }

    if (result.isComplete()) {
        // 已到达已加载目标
    } else if (result.isPartial()) {
        // 已知路径 + 虚线估计
    } else if (result.status() == PathStatus.NO_PATH) {
        // 未找到路径
    }
}

@Override
protected void onDisable() {
    if (pathRequest != null) {
        pathRequest.close();
        pathRequest = null;
    }
}
```

每次 `tick()` 内部有约 **6 ms / 20,000 次扩展**的预算，不会无限阻塞客户端。

### 2.3 自定义参数

```java
import cn.xiaozhou233.juiceaddons.pathfinding.PathSettings;
import cn.xiaozhou233.juiceaddons.pathfinding.Pathfinding;

PathSettings settings = Pathfinding.options()
        .searchRadius(64)
        .maxTargetDistance(256)
        .maxFall(3)
        .jumpHeight(1.5)
        .useJumpBoost(true)
        .thetaSmoothing(true)
        .roadGuidance(true)
        .roadWeight(0.35)
        .clearanceField(true)
        .clearanceRadius(2)
        .clearanceWeight(0.5)
        .estimateThroughUnknown(true)
        .maxUnknownDistance(96)
        .build();

PathRequest request = Pathfinding.request(goalPos, settings);
```

也可以使用默认值：

```java
PathSettings defaults = PathSettings.defaults();
```

---

## 3. PathResult 与 PathStatus

### 3.1 PathResult

```java
public record PathResult(
        PathStatus status,
        BlockPos target,
        BlockPos goal,
        BlockPos frontier,
        List<Vec3> waypoints,
        List<Vec3> unknownSegment,
        double cost
)
```

| 字段/方法 | 说明 |
|---|---|
| `status()` | 当前状态 |
| `target()` | 调用方传入的原始目标 |
| `goal()` | 实际搜索目标：解析后的可站立目标，或前沿点 |
| `frontier()` | 未加载区块时的前沿点；否则 `null` |
| `waypoints()` | 已知可走路径，`Vec3` 为实际脚部位置 |
| `unknownSegment()` | 两点虚线估计段（受 `maxUnknownDistance` 截断）；没有时为空列表 |
| `cost()` | 到 `goal()` 的当前代价；无路径时为 `Infinity` |
| `hasPath()` | 是否至少有一段已知路径 |
| `isComplete()` | 是否完整到达已加载目标（`READY`） |
| `isPartial()` | 是否包含未加载区块估计（`PARTIAL`） |
| `isSearching()` | 是否还需要继续 tick（`SEARCHING`） |
| `isIdle()` | 是否没有目标或没有客户端世界（`IDLE`） |
| `isTerminal()` | `READY/PARTIAL/NO_PATH/NO_TARGET/OUTSIDE/TOO_FAR` |

说明：

- `waypoints()` 使用实际脚部高度：半砖会带 `-0.5` 偏移，楼梯/整格为 `0`；每个点还会额外加一个很小的 `0.08` Y 偏移用于避免 z-fighting，因此 waypoint 的 Y 是“实际脚部高度 + 0.08”。
- `unknownSegment()` 只有两个点，是**估计线**，不是经过验证的可走路径。
- 列表是不可变的。
- `cost()` 是 D* Lite 从起点到 `goal` 的当前代价；`PARTIAL` 时是到前沿点的代价，不是到真实目标的代价。

### 3.2 PathStatus

| 状态 | 含义 |
|---|---|
| `IDLE` | 没有目标、没有世界，或请求尚未 tick |
| `SEARCHING` | 搜索进行中；继续 tick |
| `READY` | 已有完整路径，目标在已加载区块内 |
| `PARTIAL` | 已知路径到前沿点或最近可达点 + 到目标的虚线估计 |
| `NO_PATH` | 已加载/有界范围内没有可走路线 |
| `NO_TARGET` | 目标区块已加载，但附近没有可站立节点 |
| `OUTSIDE` | 目标在已知区域之外，或找不到前沿点，或关闭了未加载估计 |
| `TOO_FAR` | 目标距离超过 `maxTargetDistance` |

`NO_PATH` 不一定是永久结果：区块加载后搜索会自动重试。方块被放置/挖掘造成的变化不会自动触发重试，见[限制](#10-限制与注意事项)。

---

## 4. PathSettings 参数

`PathSettings` 是不可变记录，所有字段都会在构造时做范围钳制。推荐通过 `builder()` 创建。

| 字段 | 默认 | 范围 | 说明 |
|---|---:|---:|---|
| `searchRadius` | 32 | 8–128 | 起点-目标 AABB 之外的额外横向搜索余量 |
| `maxTargetDistance` | 256 | 32–512 | 玩家到目标的距离上限，超过返回 `TOO_FAR` |
| `maxFall` | 3 | 0–4 | 单步允许下落的最大格数 |
| `useJumpBoost` | true | — | 是否根据 Jump Boost 提高可攀爬高度 |
| `thetaSmoothing` | true | — | 是否用 Theta* 视线捷径平滑网格路径 |
| `roadGuidance` | true | — | 是否偏好平整开阔区域/大路 |
| `roadWeight` | 0.35 | 0–1 | 非平整地面的额外成本权重 |
| `clearanceField` | true | — | 是否启用离墙代价场 |
| `clearanceRadius` | 2 | 1–4 | 期望离墙距离 |
| `clearanceWeight` | 0.5 | 0–1 | 贴墙/狭窄通道的额外成本权重 |
| `estimateThroughUnknown` | true | — | 是否允许未加载区块的前沿 + 虚线估计 |
| `maxUnknownDistance` | 96 | 0–256 | 虚线估计段的最大 3D 长度；超过时截断，0 表示不画虚线 |
| `jumpHeight` | 0（自动） | 0–8 | 手动的最大可攀爬高度；0 表示按原版 / Jump Boost 自动计算 |

这些默认值与 DEBUG `PathFinding` 模块的默认设置一致，但 API 与模块是独立的：修改模块 GUI 不会自动影响已经创建的 API 请求。

---

## 5. 在自己的模块中集成

### 5.1 推荐生命周期

```java
private PathRequest request;
private BlockPos target;

public void setTarget(BlockPos target) {
    this.target = target == null ? null : target.immutable();
    this.closeRequest();
}

@Override
public void tick() {
    if (target == null) {
        this.closeRequest();
        return;
    }

    if (request == null) {
        request = Pathfinding.request(target, PathSettings.defaults());
    }

    PathResult result = request.tick();
    if (!result.hasPath()) {
        return;
    }

    // 使用 result.waypoints() / result.unknownSegment()
}

@Override
protected void onDisable() {
    this.closeRequest();
}

private void closeRequest() {
    if (request != null) {
        request.close();
        request = null;
    }
}
```

### 5.2 世界切换

客户端世界/维度切换后，路径请求的目标会被清空，状态回到 `IDLE`。调用方需要在进入新世界后重新 `setTarget`。

### 5.3 刷新地形缓存

`PathRequest` 内部的方块缓存不会自动感知挖掘/放置。需要刷新时：

```java
request.close();
request = Pathfinding.request(target, settings);
```

重建请求会创建新的图缓存和搜索状态。卡住、长时间运行或检测到地形变化时可以使用。

### 5.4 多请求

每个 `PathRequest` 拥有自己的 `BlockPathGraph` 和 D* Lite 状态，可以同时存在多个请求。但每个请求都有图缓存和搜索内存，不再使用时务必 `close()`。

### 5.5 低层 API

如果调用方需要自定义起点、图或搜索循环，可以直接使用：

- `PathGraph`
- `BlockPathGraph`
- `DStarLite`
- `ThetaSmoother`

大致流程：

```java
BlockPathGraph graph = new BlockPathGraph(level, settings);
graph.setBounds(minX, minY, minZ, maxX, maxY, maxZ);
graph.updatePlayerAbilities(player, settings.useJumpBoost());

DStarLite search = new DStarLite(graph);
search.reset(startNode, goalNode);

DStarLite.Status status = search.computeShortestPath(maxExpansions, deadline);
if (status == DStarLite.Status.DONE) {
    List<Long> path = search.extractPath();
}
```

节点使用 `BlockPos.asLong()` 编码。低层 API 不处理目标吸附、前沿、未加载区块或消息反馈。

---

## 6. 算法说明

### 6.1 节点与可站立判定

- 节点 = 玩家**脚部所在空气方块**的 `BlockPos`。
- 每个节点额外记录 `feetOffset`，表示实际脚部相对节点方块底部的偏移。
- 需要：
  - 脚部、头部两格可通行；
  - 下方方块碰撞箱顶面高度在 **0.5–1.0** 之间；
  - 下方不是粘液块；
  - 所在区块已加载。
- 支持：
  - 下半砖 `0.5`
  - 上半砖/楼梯 `1.0`
  - 耕地/土径 `0.9375`
  - 箱子/床等
- 不把以下作为可站立地板：
  - 地毯、薄雪层（顶面 < 0.5）
  - 栅栏、墙（顶面 > 1.0）
  - 粘液块（显式排除）
  - 水、岩浆

### 6.2 邻接与高度

- 8 个水平方向。
- 垂直候选：
  - 同层
  - 上跳（由 `useJumpBoost` 决定最大高度）
  - 下落最多 `maxFall` 格
- 向上跳时检查起跳点的头部净空：至少需要 `高度差 + 1.8` 格的连续可通行空间；低天花板下不会生成穿过头顶方块的跳跃路径。
- 对角线会检查两侧列，防止切角/挤过斜缝。
- 下落会检查整段身体通道是否可通行。
- 台阶高度比较使用**实际脚部高度差**，避免把半砖当整格产生假的 1.5 格跳跃。

### 6.3 代价

```text
base  = 1.0（正交） / √2（对角）
cost  = base + 1.2 * |实际高度差|
      + roadWeight      * (1 - roadScore)      * base
      + clearanceWeight * (1 - clearance / R)  * base
```

- **Road Score**：目标节点脚下 3×3 在同一高度可站立的比例。
- **Clearance**：脚/头两格向 8 个方向探测到最近墙/阻挡的距离。
- 两项惩罚都只增加成本，因此启发函数保持可采纳和一致。

### 6.4 Jump Boost

按原版跳跃物理计算最大跳跃高度，留 0.05 安全余量并向下取整到 0.5：

| 效果 | 最大可攀爬高度 |
|---|---:|
| 无 | 1.0 |
| Jump Boost I | 1.5 |
| Jump Boost II | 2.0 |
| Jump Boost III | 3.0 |
| Jump Boost IV | 4.0 |
| Jump Boost V | 5.0 |

效果获得/消失时，搜索会自动重置并使用新的高度。

如果服务器或模组修改了跳跃物理，可以在 `PathFinding` 的 `Jump Height` 中手动填写最大可攀爬高度（0 表示自动）。该值也会被 `AutoWalk` 和公共 API 的 `PathSettings.jumpHeight(...)` 使用。

### 6.5 D* Lite

- 增量维护 `g` / `rhs` 和优先队列。
- 玩家移动时 `updateStart`，通过 `km` 保持队列一致。
- 每次 tick 有约 6 ms / 20,000 次扩展预算，可分帧完成。
- 使用 `revision` 计数器避免静止时每 tick 重复提取路径。
- 路径提取使用 `cost + g` 贪心，带环检测和长度上限。
- 目标/前沿变化导致重建搜索时，旧路径会保留到新路径提取完成，避免自动行走中途丢失路径。

### 6.6 Theta\*

- 在 D* Lite 的网格路径上做贪心最远视线捷径。
- 每个保留点尝试直接连到路径末尾，若视线可走则跳过中间节点。
- 视线沿线段每 0.25 格采样，检查脚/头空间、站立面和高度变化。
- 单项水平/垂直限制使用当前 `maxStepUp` / `maxFall`；上升超过 0.6 格的跳跃边不会被平滑，保留网格跳跃节点。
- 检查次数有上限（128），并且整个平滑过程有约 2 ms 时间预算；超过任一项时保留剩余原始路径。
- **平滑结果稳定缓存**：D* 起点每 tick 移动会让 `revision` 变化并重新做 Theta*；如果每次都重新挑「最远可见点」，折线会每 tick 被重新拉弯。现在只要新 raw path 仍包含缓存折线前方几个节点，就继续使用缓存折线并按**玩家所在的路径段**裁剪；目标变化、路线分叉、偏离缓存路径超过 2 格、前进约 8 格或每 1 秒都会重新平滑。这样既不会每 tick 抖，也会随移动/绕路动态更新。

### 6.7 搜索范围

- 以起点和目标构成 AABB，外扩 `searchRadius`。
- `NO_PATH` 时会逐步扩大 AABB 重试：
  - 额外 +32 → +64 → +96 → +128
- 所有重试都失败后才真正返回 `NO_PATH`。
- 直径/垂直范围受世界高度限制。

---

## 7. 未加载区块

### 7.1 原则

**D* Lite 只搜索已加载区块。** 未加载位置不会调用 `getBlockState`，避免把未加载区域误判为空气。

> 26.x 的 `ClientLevel.hasChunk(...)` 被重写为恒返回 `true`，不能用来判断客户端区块是否已加载；缺失区块会被读成全空气的 `emptyChunk`，把未知区域变成不可通行的“虚空墙”。寻路统一使用 `BlockPathGraph.isChunkLoaded(...)`，内部走 `level.getChunkSource().hasChunk(...)`（`getChunk(..., FULL, false) != null`），在单机与服务器上都反映客户端真实已加载的区块。

### 7.2 PARTIAL

当目标或“玩家 → 目标”直线经过未加载区块时：

1. 沿射线找到最后一个已加载的可站立前沿点 `F`；
2. D* Lite 计算到 `F` 的已知路径；
3. `F → 目标` 作为两点虚线估计段返回（长度受 `maxUnknownDistance` 截断，0 时不画）；
4. 状态为 `PARTIAL`，`frontier = F`，`goal = F`。

API 返回值：

- `waypoints()`：已知路径，终点是 `F`；
- `unknownSegment()`：`F → 原始目标` 的估计线；
- `frontier()`：`F`；
- `goal()`：`F`（PARTIAL 时）。

> `unknownSegment` 不是经过验证的可走路径，调用方不要直接把它当成可行走路线。

### 7.3 区块加载/卸载

全局 `PathEvents` 统一监听：

- `CHUNK_UNLOAD`：只清理该区块的节点/道路缓存。只有当卸载的区块确实影响当前目标、前沿或剩余路径时，才在 250 ms 防抖后重置搜索；玩家身后区块卸载不会打断路径。
- `CHUNK_LOAD`：如果当前状态是 `NO_PATH`，安排重试；如果正处于前沿模式或 best-effort 局部路径，强制重新探测/重算，使已加载区域扩大后路径自动延长，不需要重新设置目标。
- `AFTER_CLIENT_LEVEL_CHANGE`：清空目标、缓存和搜索状态。

每个 `PathPlanner`/`PathRequest` 使用自己的已读事件版本，不重复注册监听器。

### 7.4 前沿刷新

- 前沿点是**稳定目标**：只有当前沿点不可站立、落在玩家身后、玩家接近到约 8 格，或前方有新区块加载（需要重新探测边界）时才重新探测，避免每 10 tick 换目标导致反复重启 D* Lite。
- 目标区块加载后，`PARTIAL` 会自动转成 `READY`；已有的已知路径会保留到新路径重新提取完成。
- `maxUnknownDistance` 限制虚线估计段长度；超过时只截断虚线，仍返回 `PARTIAL` 的已知路径，不再直接 `OUTSIDE`（`estimateThroughUnknown = false` 时仍返回 `OUTSIDE`）。
- 目标/前沿变化需要重建搜索时，旧的已知路径会暂时保留，`AutoWalk` 可以继续沿旧路径前进，直到新路径就绪。

### 7.5 不可达目标的兜底（best-effort）

D* Lite 从目标反向搜索；如果目标在另一个已加载区块连通块里（被水、断崖、1 格空隙、跑酷点隔开），它只能返回 `NO_PATH`。为了不直接丢空，规划器会再跑一个**有界前向 A\***（参考 Baritone 的 `bestSoFar`）：

1. 从玩家当前节点朝目标方向扩展，只走已加载、可站立的节点；
2. 记录启发式上离目标最近的可达节点；
3. 返回从玩家到该节点的已知路径，并把剩下的部分作为虚线估计；
4. 状态为 `PARTIAL`，`frontier` / `goal` 为该可达终点。

只有前进距离不足 8 格时才真正返回 `NO_PATH`。缓存的 best-effort 路径会在玩家移动约 8 格或每 250 ms 时重算；区块加载后会标记重算（250 ms 节流），失败的计算 1 秒后才重试。该兜底受 `estimateThroughUnknown` 开关控制。

---

## 8. DEBUG 模块 PathFinding

### 8.1 基本信息

- 分类：`DEBUG`
- 默认关闭
- 指令自动开启：

```text
/ja path <x> <y> <z>
/ja path clear
/ja path
```

坐标支持 `~` / `~offset` 相对玩家脚部：

```text
/ja path ~ ~ ~10
```

`/juiceaddons path ...` 和 `/JuiceAddons path ...` 同样可用。

设置目标后会自动开启 `PathFinding` 模块并渲染路径。

### 8.2 模块设置

**Display**

| 设置 | 默认 | 说明 |
|---|---:|---|
| Render Path | true | 渲染路径线 |
| Render Search Nodes | false | 渲染 D* Lite 扩展节点 |
| Line Width | 2.0 | 路径线宽 1.0–6.0 |

**Search**

| 设置 | 默认 | 说明 |
|---|---:|---|
| Search Radius | 32 | 搜索横向余量 8–128 |
| Max Target Distance | 256 | 目标距离上限 32–512 |
| Max Fall | 3 | 单步最大下落 0–4 |
| Jump Height | 0（自动） | 最大可攀爬高度 0–8；0 表示按原版 / Jump Boost 自动计算 |
| Use Jump Boost | true | 使用跳跃提升提高可攀爬高度 |
| Estimate Through Unknown | true | 是否绘制前沿后的虚线估计 |
| Max Unknown Distance | 96 | 虚线估计最大距离 0–256 |

**Optimization**

| 设置 | 默认 | 说明 |
|---|---:|---|
| Theta* Smoothing | true | 任意角平滑 |
| Road Guidance | true | 优先平整大路 |
| Road Weight | 0.35 | 非大路成本权重 0–1 |
| Clearance Field | true | 启用离墙代价场 |
| Clearance Radius | 2 | 期望离墙距离 1–4 |
| Clearance Weight | 0.5 | 贴墙成本权重 0–1 |

### 8.3 渲染

- 已知路径：绿色实线 `0xFF3DFF7A`
- 跳跃/下落段用 L 形折线绘制，避免直线穿过台阶或悬崖方块
- 未知估计：amber 虚线 `0xFFFFB300`
- 目标：已知金色 `0xFFFFC400`，未知 amber
- 前沿点：amber 点标记
- 搜索节点：半透明青色点，最多 512 个
- 全部使用 `Gizmos` 并设置为始终置顶，可穿墙看见

### 8.4 消息

`msg.path.*` 包括：

- 目标设置/清除
- 估计路线
- 无路径
- 目标不可站立
- 目标在已知区域外
- 目标太远

API 请求本身是静默的，不会发送这些聊天消息；消息只属于 DEBUG 模块。

---

## 9. 自动行走 AutoWalk

### 9.1 基本信息

- 分类：`DEBUG`
- 默认关闭
- 通过指令设置目标并自动开启：

```text
/ja walk <x> <y> <z>
/ja walk clear
/ja walk
```

坐标同样支持 `~` / `~offset` 相对玩家脚部：

```text
/ja walk ~ ~ ~20
```

`/ja walk` 使用自己的 `PathRequest` 行走；默认同时把目标同步给 `PathFinding` 渲染器（`AutoWalk → Display → Sync Path Renderer`），所以能看到路径。关闭该设置后两者独立，需要看路径时使用 `/ja path` 或手动开启 `PathFinding`。

`/ja walk clear` 只清除目标并停止移动，不会禁用 `AutoWalk` 模块。

### 9.2 工作原理

每个客户端 tick：

1. 读取当前目标，创建或复用 `PathRequest`。
2. 使用 `PathFinding` 模块的设置快照作为搜索参数。
3. 调用 `PathRequest.tick()` 增量搜索。
4. 把玩家当前位置投影到路径折线上（按 3D 距离选择路段，避免上下重叠的盘山路选错层），再沿水平方向前进约 `lookAhead` 距离，得到路径切线方向；相机沿**切线**看，而不是朝「玩家→路径点」的收敛点看。
5. 转向不是直接跳到目标角，而是每 tick 限速逼近（比例增益 + 每 tick 最大转角）；`Aim Smoothing` 开启时使用更小的增益和步长。垂直路段（切线水平长度接近 0）暂停等待。
6. 横向偏差用 **A/D 平移**修正（超过 0.35 格开始、回到 0.2 格停止），相机不需要为了回到路径而左右摆；偏移方向按路径左法线计算。
7. 转向通过 `RotationManager`：偏差 ≤20° 时用带反应延迟/轻微手抖的人性化瞄准，更大的转向用紧急瞄准；重瞄受 120–160 ms 随机间隔、4° 死区和 10° 目标变化阈值限制。
8. 朝向与路径方向夹角小于 `yawTolerance` 后，通过 `KeyMapping` 注入前进/跳跃/冲刺/平移。

行为要点：

- **只跟随已知路径**：`PARTIAL` 时走到前沿点（或 best-effort 的最近可达点）后暂停，等待区块加载/路径延长，不会沿虚线估计段行走；默认无限等待，路径延长后自动继续。
- **持续重规划**：D* Lite 每 tick 根据玩家当前位置更新起点，偏离路径后会自动修正。
- **到达判定**：玩家与最后一个 waypoint 的距离小于 `arriveDistance` 时视为到达。
- **跳跃**：路径附近存在高于玩家脚部 0.6 格以上的 waypoint 时按下跳跃键。
- **输入恢复**：暂停或停止时会恢复前进/跳跃/冲刺键在接管前的按下状态。
- **设置生效**：`PathFinding` 的 Search/Optimization 设置变化会立即重建请求；`terrainRefresh` 大于 0 时还会定期重建请求以拾取方块变化（重建期间会短暂停止，默认关闭）。

### 9.3 模块设置

**Movement**

| 设置 | 默认 | 范围 | 说明 |
|---|---:|---:|---|
| Look Ahead | 3.0 | 1.0–4.0 | 沿路径瞄准的前视距离 |
| Arrive Distance | 0.8 | 0.3–2.0 | 距最后一个 waypoint 多近算到达 |
| Rotation Speed | 1.0 | 0.2–3.0 | `RotationManager` 速度倍率 |
| Aim Smoothing | true | — | 更强的转向限速平滑：视角更稳，但转向稍慢 |
| Yaw Tolerance | 35 | 10–60 | 允许偏离路径切线方向的最大角度；超过才停下转向 |
| Sprint | true | — | 路径较长且视角对齐时冲刺 |
| Jump | true | — | 路径需要上台阶时跳跃 |

**Display**

| 设置 | 默认 | 说明 |
|---|---:|---|
| Sync Path Renderer | true | 把 AutoWalk 目标同步给 PathFinding 渲染器 |

**Safety**

| 设置 | 默认 | 范围 | 说明 |
|---|---:|---:|---|
| Cancel On Manual Input | true | — | 按下 S/潜行时停止 |
| Auto Disabled | true | — | 切换世界时自动禁用模块 |
| Stuck Timeout (ms) | 1000 | 200–5000 | 多久没有位移后尝试恢复 |
| Terrain Refresh (ms) | 0 | 0–10000 | 定期重建路径请求；0 关闭（重建期间会短暂停止） |

### 9.4 暂停与恢复

以下情况会释放按键并暂停移动，但保留目标和搜索请求：

- 打开了任意 GUI 界面；
- 玩家在载具上、飞行、鞘翅滑翔、旁观、死亡、睡觉；
- 玩家在水中或岩浆中；
- 正在旋转且视角偏差超过 `yawTolerance`；
- `PARTIAL` 已到达前沿点/最近可达点（无限等待路径延长）；
- 暂时没有路径或搜索尚未产生 waypoint。

手动按下 S 或潜行（Shift）时默认会停止自动行走（目标保留）；切换世界时默认自动禁用模块。卡住时依次尝试：跳跃 → 重建请求（最多两次）→ 停止并提示。

### 9.5 消息

`msg.walk.*`：

- 用法、目标设置/清除、坐标错误、不在世界中

`msg.autowalk.*`：

- 启用/禁用、到达、手动输入取消、卡住
- 无路径、目标太远、目标不可达
- 路径暂停在前沿/最近可达点（等待延长）
- 世界切换

### 9.6 在其他模块中调用

`AutoWalk` 是客户端单例；调用必须在客户端线程，且同一时间只有一个目标（再次 `start` 会替换目标）。

```java
import cn.xiaozhou233.juiceaddons.module.modules.debug.AutoWalk;
import net.minecraft.core.BlockPos;

AutoWalk walker = AutoWalk.get(); // 模块已注册时非 null

// 可选：监听状态变化（客户端线程回调）
AutoWalk.StatusListener listener = status -> {
    switch (status.state()) {
        case ARRIVED -> { /* 到达 */ }
        case NO_PATH, CANCELLED -> { /* 失败/取消 */ }
        default -> {}
    }
};
walker.addStatusListener(listener);

// 设置目标、启用模块；Sync Path Renderer 开启时同时更新 PathFinding 渲染目标
walker.start(new BlockPos(100, 70, 100));

// 随时查询状态（不阻塞）
AutoWalk.Status status = walker.status();
AutoWalk.State state = status.state();
BlockPos target = status.target();
BlockPos goal = status.goal();
double remaining = status.remainingDistance(); // 到已知路径末端/目标；无玩家时为 NaN
String detail = status.detail();              // 内部 PathStatus 名称

// 只清目标、停止移动，模块保持启用（等同于 /ja walk clear）
walker.clearTarget();

// 清目标并禁用模块
walker.stop();

// 取消监听
walker.removeStatusListener(listener);
```

状态：

| 状态 | 含义 |
|---|---|
| `IDLE` | 模块未启用或没有目标 |
| `SEARCHING` | 正在搜索/尚未生成路径 |
| `WALKING` | 正在按路径前进 |
| `WAITING` | 已到 `PARTIAL` 路径末端（前沿/最近可达点），等待路径延长 |
| `PAUSED` | GUI、水面、载具、转向未对齐等临时暂停 |
| `ARRIVED` | 已到达目标 |
| `NO_PATH` | 无路径、目标不可达或太远 |
| `CANCELLED` | 手动输入或卡住取消 |

说明：

- 行走时使用的搜索参数来自 `PathFinding` 模块的设置；`AutoWalk` 自己的设置（Look Ahead、Yaw Tolerance 等）通过 ClickGUI 配置。
- `start` 会启用模块，因此会像 `/ja walk` 一样发送启用/目标/到达等聊天消息。
- `clearTarget` 保留模块启用状态；`stop` 会禁用模块。
- 监听器只在**状态或目标变化**时触发，不会每 tick 触发；需要连续数据时轮询 `status()`。

---

## 10. 限制与注意事项

1. **仅客户端**：所有 API 和渲染必须在客户端线程调用。
2. **起点固定为本地玩家**：高层 API 不支持任意起点；需要时使用低层 `BlockPathGraph` + `DStarLite`。
3. **只搜索已加载区块**：未加载区域通过前沿 + 虚线估计表示，不参与真实寻路。
4. **不自动刷新方块变化**：挖掘/放置方块后，`PathRequest` 的图缓存可能仍是旧的。需要重建请求或等待区块卸载/重载。
5. **不支持门、活板门交互**：关闭的门会当作阻挡。
6. **不支持爬梯、游泳、鞘翅、载具寻路**：`AutoWalk` 遇到这些状态会暂停移动。
7. **不支持 2 格水平跳跃**：例如跳过 1 格宽缺口；只有垂直台阶/下落。
8. **地板范围**：顶面低于 0.5 的地毯/薄雪、高于 1.0 的栅栏/墙不作为地板。
9. **粘液块**：不作为地板，节点不会落在粘液块上；路径会绕行。
10. **Jump Boost / 跳跃**：会检查起跳点头顶净空，但没有模拟完整抛物线、中途天花板或落地位置；复杂地形仍可能卡住。
11. **切换世界会清空目标**：API 请求回到 `IDLE`；`AutoWalk` 默认自动禁用，需要重新 `/ja walk`。
12. **多请求需要 close()**：每个请求都持有自己的图缓存。
13. **一次性 `findPath` 可能返回 `SEARCHING`**：长路径请使用 `PathRequest`。
14. **旋转不属于寻路 API**：路径只提供 waypoint；`AutoWalk` 通过 `RotationManager` 处理视角，其他调用方需要自己实现。
15. **模块与 API 相互独立**：`/ja path` 只影响 DEBUG 渲染器；`AutoWalk` 使用自己的请求和 `PathFinding` 的设置快照。默认会把 walk 目标同步到渲染器（`Sync Path Renderer`），关闭后两者独立。
16. **`AutoWalk` 只注入前进/跳跃/冲刺键**：不注入左右平移，靠转向对准 waypoint；不会开门、使用物品或与方块交互。
17. **按键注入会覆盖原版按键状态**：暂停/停止时会尽量恢复接管前的状态，但接管期间玩家手动按下的同一按键可能被覆盖。
18. **跳跃是单次按键**：没有检查空中轨迹、低天花板或落地位置，复杂地形仍可能卡住并触发恢复逻辑。
19. **目标不会持久化**：`AutoWalk` 的目标只保存在内存中，重启客户端或切换世界后需要重新 `/ja walk`。

---

## 11. 常见问题

### 为什么提示 `No path`，但我看得到绕路？

可能原因：

- 起点在宽粘液平台上，附近 8 格内没有可站立节点；
- 绕路超出了初始 AABB，且超过自适应扩展上限；
- 绕路经过未加载区块（只走已知区域）；
- 目标在墙内/不可站立；
- 方块变化后缓存未刷新。

处理：

- 移动一下起点；
- 增大 `Search Radius`；
- 等待区块加载；
- 重建请求；
- 检查目标是否可站立。

### `PARTIAL` 是什么？

已加载区块内有一段已知路径，剩余部分用虚线估计（目标在未加载区，或目标不可达时走到最近可达点）。虚线不是可走路径；`unknownSegment()` 为空表示没有画估计段（`maxUnknownDistance = 0`）。

### 为什么长途行走会走走停停？

常见原因：

- 路线进入未加载区块，`AutoWalk` 在前沿点等待客户端加载区块；这是有意的安全行为。
- 旧版本会在任意区块卸载时重置整次搜索，玩家身后的区块不断卸载，就会周期性丢路径。现在只清理该区块缓存，并且只在与目标/前沿/剩余路径相关时重启搜索。
- 前沿点以前每 10 tick 重选一次，目标频繁变化会反复重启 D* Lite。现在前沿点保持稳定，只有失效、落到身后或玩家接近时才刷新。
- 目标/前沿变化时旧路径会暂时保留，搜索完成后才替换，避免搜索期间完全停下。

如果仍然频繁停顿，可以检查 `Max Unknown Distance`、视野距离，或临时用 `/ja path` 观察路径是否总在某个前沿点结束。

### 为什么路径线在台阶上会略微偏移？

路径点使用实际脚部高度，并额外加了 `0.08` 的 Y 偏移，避免和方块表面发生 z-fighting。

### 为什么粘液块不寻路？

粘液块被显式排除为地板，节点不会生成在粘液块上方；路径会绕开。

### 为什么挖掉方块后路径没变？

图缓存不会自动感知方块更新。重建 `PathRequest` 可以刷新地形。

### 如何让其他模块使用？

使用 `Pathfinding.request(...)` + `PathRequest.tick()`，或一次性 `Pathfinding.findPath(...)`。完整示例见[第 5 节](#5-在自己的模块中集成)。

### 能否自动行走？

可以。使用 `/ja walk <x> <y> <z>` 设置目标，`AutoWalk` 会自动开启并沿已知路径行走。它只走到已知路径的前沿点，不会沿未加载区块的虚线行走。若只想查看路径，使用 `/ja path`。

### 自动行走为什么在悬崖边停下？

`AutoWalk` 只跟随 `waypoints()`。`PARTIAL` 表示路径只到前沿点或最近可达点，虚线只是估计，不会被执行；等区块加载/路径延长后会自动继续。

---

## 12. 文件索引

| 文件 | 作用 |
|---|---|
| `pathfinding/Pathfinding.java` | 公共 API 门面 |
| `pathfinding/PathRequest.java` | 增量请求、生命周期 |
| `pathfinding/PathResult.java` | 结果记录 |
| `pathfinding/PathStatus.java` | 公共状态 |
| `pathfinding/PathSettings.java` | 参数/builder |
| `pathfinding/PathGraph.java` | 图接口 |
| `pathfinding/BlockPathGraph.java` | 方块图、高度、代价、视线 |
| `pathfinding/DStarLite.java` | 增量搜索 |
| `pathfinding/ThetaSmoother.java` | 平滑 |
| `pathfinding/PathPlanner.java` | 会话、前沿、缓存、渲染数据 |
| `pathfinding/PathEvents.java` | 全局区块/世界事件 |
| `module/modules/debug/PathFinding.java` | DEBUG 模块/渲染 |
| `module/modules/debug/AutoWalk.java` | DEBUG 自动行走模块 |
| `command/CommandManager.java` | `/ja path` 与 `/ja walk` 指令 |
