# 多版本开发指南（默认 26.2）

本项目的默认开发版本是 **Minecraft 26.2**：

- `stonecutter.active '26.2'`
- `vcsVersion = '26.2'`
- 根目录 `src/` 默认保持 26.2 写法
- 构建时同时产出 26.2 和 26.3 两个 jar

构建配置与目录说明见 [`building.md`](building.md)。

---

## 1. 核心规则

> **当前 `stonecutter.active` 是哪个版本，`src/` 就按哪个版本写。另一个版本由 Stonecutter 自动生成。**

默认状态下：

```text
src/          → 26.2 写法，直接编译
versions/26.3 → 由 26.2 源码自动转换后编译
```

---

## 2. 日常开发四步

```bash
# 1. 切到要开发的版本（默认 26.2）
./gradlew stonecutterSwitchTo26.2

# 2. 正常修改 src/ 里的 Java 代码

# 3. 运行当前版本
./gradlew :26.2:runClient
# 或者 IDE 里用 "Minecraft Client 26.2"

# 4. 提交前确认两个版本都能编译
./gradlew buildAll
```

如果只是两个版本 API 完全一致的业务逻辑，这样就够了，不需要任何特殊写法。

---

## 3. 遇到版本差异时怎么选

| 情况 | 写法 |
| --- | --- |
| 类名 / 包名 / 常量只是改名 | 在 `stonecutter.gradle` 里加**全局替换** |
| 方法签名、构造器、行为不同 | 用 `//? if ...` **条件代码** |
| 整个类只在一个版本存在 | 条件包住 import 和使用处 |
| 依赖版本不同 | 改 `stonecutter.properties.toml` |

优先用全局替换，其次才用条件代码。条件代码越多，维护成本越高。

---

## 4. 纯改名：写进替换表

例如 26.3 把 `OldName` 改名成了 `NewName`。默认源码写 26.2 的 `OldName`，在 `stonecutter.gradle` 加：

```groovy
stonecutter.parameters {
    replacements.string(current.parsed.matches('<26.3')) {
        replace 'new.package.NewName', 'old.package.OldName'
    }
}
```

规则：

- 左边是 26.3 名称，右边是 26.2 名称。
- 默认 `src/` 写右边的 26.2 名称。
- 构建 26.3 时自动换成左边；切到 26.3 开发时源码也会变成左边。
- **字符串替换是双向的**，切回 26.2 会自动还原。

现有例子：

```groovy
replace 'com.mojang.renderpearl.api.pipeline.RenderPipeline',
        'com.mojang.blaze3d.pipeline.RenderPipeline'
replace 'InputConstants.Type.KEYBOARD', 'InputConstants.Type.KEYSYM'
```

---

## 5. 方法/构造器不同：用条件代码

模板：

```java
//? if >=26.3 {
/* 仅 26.3+ 的代码
*///?} else {
// 26.2 代码
//?}
```

要点：

- **当前活动版本的分支保持正常代码**，另一个分支用 `/* ... *///?}` 包住。
- 两个分支都必须是合法 Java。
- 切换版本时 Stonecutter 会自动翻转注释。
- 默认活动版本是 26.2，所以默认状态下 26.2 分支是正常代码。

仓库里的真实例子（`AccountManager`，默认 26.2 状态）：

```java
//? if >=26.3 {
/*UserApiService userApiService =
    com.mojang.authlib.services.MinecraftServicesDiscoveryService.create(proxy, true)
        .createUserApiService(user.getAccessToken());
*///?} else {
com.mojang.authlib.Environment environment =
    EnvironmentParser.getEnvironmentFromProperties()
        .orElse(com.mojang.authlib.yggdrasil.YggdrasilEnvironment.PROD.getEnvironment());
UserApiService userApiService =
    new com.mojang.authlib.yggdrasil.YggdrasilUserApiService(
        user.getAccessToken(), proxy, environment);
//?}
```

常用条件：

```java
//? if >=26.3          // 26.3 及以上
//? if <26.3           // 26.2
//? if ~26.2           // 26.2.x
```

---

## 6. 新增依赖 / 升级版本

所有版本相关的东西都在 `stonecutter.properties.toml`：

```toml
# 两个版本共用
deps.fabric_loader = "0.20.1"

["26.2"]
mod.mc_compat = "~26.2"
deps.fabric_api = "0.161.2+26.2"
deps.modmenu = "20.0.5"

["26.3"]
mod.mc_compat = "~26.3"
deps.fabric_api = "0.169.4+26.3"
deps.modmenu = "21.0.3"
```

在 `build.gradle` 里用：

```groovy
implementation "net.fabricmc.fabric-api:fabric-api:${sc.properties.get('deps.fabric_api')}"
```

不要把版本号重新写回 `build.gradle` 或 `gradle.properties`。

---

## 7. 运行和调试

```bash
./gradlew :26.2:runClient
./gradlew :26.3:runClient
```

IDE 里已有两个配置：

- `Minecraft Client 26.2`
- `Minecraft Client 26.3`

不要用根项目的 `runClient` 别名：它不是 `JavaExec` 任务，`--args` / `--debug-jvm` 会报错。
运行目录统一是根目录的 `run/`。

---

## 8. 提交前检查清单

```bash
# 1. 切回默认版本 26.2
./gradlew stonecutterSwitchTo26.2

# 2. 两个版本都构建
./gradlew buildAll

# 3. 确认 diff 只有你真正改的业务代码
git status
git diff --stat
```

**重要**：仓库默认版本是 26.2。如果在 26.3 状态下直接提交，`git diff` 会出现大量
“26.3 方言”的改动，例如：

```diff
- com.mojang.blaze3d.pipeline...
+ com.mojang.renderpearl.api.pipeline...
- InputConstants.Type.KEYSYM
+ InputConstants.Type.KEYBOARD
```

这些是切换版本产生的，不是业务修改。提交前一定切回 26.2。

---

## 9. 常见坑

1. **在 26.2 状态下写 26.3 的类名**：会编译失败。要写 26.3 API 时先切到 26.3。
2. **条件代码只包一半**：`//? if {` 和 `//?}` 必须成对，且两个分支都要能编译。
3. **直接改 `versions/*/build/generated`**：那是生成文件，会被覆盖。只改 `src/`。
4. **忘记 `buildAll`**：只跑当前版本，另一个版本可能已经编译失败。
5. **新增版本只改 `settings.gradle`**：还要在 `stonecutter.properties.toml` 加对应表。
6. **提交时带着版本切换差异**：提交前 `stonecutterSwitchTo26.2`。

---

## 10. 最省事的习惯

> 切到目标版本写代码 → 当前版本跑一遍 → 切回 26.2 → `buildAll` → 提交。
