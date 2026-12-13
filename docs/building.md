# 多版本构建（Minecraft 26.2 / 26.3）

JuiceAddons 使用 [Stonecutter](https://stonecutter.kikugie.dev/) 从同一份 `src/` 源码同时构建
Minecraft **26.2** 和 **26.3**。两个版本各自产出独立 jar，互不影响。
默认开发版本为 **26.2**，日常写法见 [`multiversion-guide.md`](multiversion-guide.md)。

构建环境：

| 组件 | 版本 |
| --- | --- |
| Gradle | 9.8.2 |
| Java | 25 |
| Fabric Loom | `1.19-SNAPSHOT` |
| Stonecutter | `0.10.1` |

---

## 1. 快速开始

```bash
# 同时构建所有支持的版本
./gradlew buildAll

# 只构建某一个版本
./gradlew :26.2:build
./gradlew :26.3:build

# 切换当前活动版本（会影响 IDE 中 src/ 的 API 名称与条件注释）
./gradlew stonecutterSwitchTo26.2
./gradlew stonecutterSwitchTo26.3
```

构建产物：

```text
versions/26.2/build/libs/juiceaddons-<mod.version>+26.2.jar
versions/26.2/build/libs/juiceaddons-<mod.version>+26.2-sources.jar
versions/26.3/build/libs/juiceaddons-<mod.version>+26.3.jar
versions/26.3/build/libs/juiceaddons-<mod.version>+26.3-sources.jar
```

---

## 2. 项目结构

```text
JuiceAddons/
├── settings.gradle                  # 注册 Stonecutter 与版本节点
├── stonecutter.gradle               # 控制器：活动版本、全局替换、buildAll
├── stonecutter.properties.toml      # 各版本依赖与 mod 元数据
├── build.gradle                     # 版本模板：所有节点共用的构建逻辑
├── src/                             # 共享源码（当前活动版本的写法）
│   ├── main/java/...
│   └── main/resources/fabric.mod.json
└── versions/                        # Stonecutter 生成的节点目录（构建产物）
    ├── 26.2/build/...
    └── 26.3/build/...
```

### `settings.gradle`

```groovy
plugins {
    id 'dev.kikugie.stonecutter' version '0.10.1'
}

stonecutter {
    kotlinController = false        // 本项目使用 Groovy DSL
    centralScript = 'build.gradle'

    create(rootProject) {
        versions '26.2', '26.3'     // 支持的 Minecraft 版本
        vcsVersion = '26.2'         // 默认/提交时使用的版本
    }
}
```

### `stonecutter.gradle`

```groovy
stonecutter.active '26.2'           // 默认开发版本，必须在控制器中赋值且只能赋值一次

stonecutter.parameters {
    // 源码默认使用 26.2 的类名；构建 26.3 时由 Stonecutter 自动替换
    replacements.string(current.parsed.matches('<26.3')) {
        replace 'com.mojang.renderpearl.api.pipeline.RenderPipeline',
                'com.mojang.blaze3d.pipeline.RenderPipeline'
        // ...其余替换见文件
    }
}

tasks.register('buildAll') {
    group = 'build'
    dependsOn stonecutter.tasks.names('build')
}
```

### `stonecutter.properties.toml`

共享属性放在文件顶层，版本相关属性放在 `["<版本>"]` 表里：

```toml
mod.id = "juiceaddons"
mod.version = "1.2.3"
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

在 `build.gradle` 中通过 `sc.properties.get("deps.fabric_api")` 读取。

### `build.gradle`

`build.gradle` 会为每个版本节点各执行一次，因此所有版本相关逻辑都从 `sc` 读取：

```groovy
def modVersion = sc.properties.get('mod.version')

version = "${modVersion}+${sc.current.version}"
base.archivesName = sc.properties.get('mod.id')

dependencies {
    minecraft "com.mojang:minecraft:${sc.current.version}"
    implementation "net.fabricmc.fabric-api:fabric-api:${sc.properties.get('deps.fabric_api')}"
    // ...
}
```

`fabric.mod.json` 中的占位符也在 `processResources` 中展开：

```json
"depends": {
  "fabricloader": ">=${loader}",
  "minecraft": "${minecraft}"
}
```

### CI

`.github/workflows/build.yml` 使用 `./gradlew buildAll`，并上传
`versions/*/build/libs/` 下的两个版本 jar。

---

## 3. 活动版本与构建原理

Stonecutter 把每个 Minecraft 版本注册为 `versions/<版本>/` 下的 Gradle 子项目。

- **活动版本**（`stonecutter.active`，默认 `26.2`）直接编译根目录的 `src/`。
- **非活动版本** 编译 `versions/<版本>/build/generated/stonecutter/` 下的处理结果。
- 处理过程包括：
  - 展开/注释 `//? if ...` 条件代码；
  - 应用 `stonecutter.gradle` 中注册的全局替换。

因此：

> 根目录 `src/` 始终应保持“活动版本”的写法。默认活动版本是 26.2，所以源码里直接写 26.2 的类名。

切换版本时（`stonecutterSwitchTo26.2` 或 IDE 插件），Stonecutter 会把目标版本的处理结果合并回
`src/`，包括条件注释和替换，因此来回切换是安全的、可逆的。

---

## 4. 版本差异写法

### 4.1 条件代码

使用 Stonecutter 注释语法，以当前项目为例：

```java
if (account.type == Account.Type.ONLINE) {
  Proxy proxy = accessor.juiceaddons$getProxy();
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

  accessor.juiceaddons$setUserApiService(userApiService);
}
```

默认活动版本（26.2）下 26.2 分支是正常代码，26.3 分支被注释；切到 26.3 时会自动反转。

常用语法：

```java
//? if >=26.3 {
/* 仅 26.3+ 的代码
*///?} else {
// 26.2 代码
//?}

//? if <26.3
someOldMethod();
```

### 4.2 全局替换

纯重命名不需要写条件注释，直接登记在 `stonecutter.gradle`：

| 26.3 名称（构建 26.3 时） | 26.2 名称（默认源码写法） |
| --- | --- |
| `com.mojang.renderpearl.api.pipeline.RenderPipeline` | `com.mojang.blaze3d.pipeline.RenderPipeline` |
| `com.mojang.renderpearl.api.textures.*` | `com.mojang.blaze3d.textures.*` |
| `com.mojang.authlib.services.ProfileResult` | `com.mojang.authlib.yggdrasil.ProfileResult` |
| `InputConstants.Type.KEYBOARD` | `InputConstants.Type.KEYSYM` |
| `InputConstants.isKeyDown(key)` | `InputConstants.isKeyDown(minecraft.getWindow(), key)` |

默认 `src/` 写右侧的 26.2 名称；构建 26.3 时 Stonecutter 会自动换成左侧。
字符串替换是双向的：切到 26.3 开发时源码会变成左侧写法，切回 26.2 时再还原。

### 4.3 已处理的 26.2 → 26.3 API 变化

| 功能 | 26.2 | 26.3 |
| --- | --- | --- |
| 渲染管线 / GPU 纹理 | `com.mojang.blaze3d.pipeline` / `textures` | `com.mojang.renderpearl.api.pipeline` / `textures` |
| 用户档案 | `authlib.yggdrasil.ProfileResult` | `authlib.services.ProfileResult` |
| 在线账号 API | `YggdrasilUserApiService` | `MinecraftServicesDiscoveryService.create(...)` |
| 键盘枚举 | `InputConstants.Type.KEYSYM` | `InputConstants.Type.KEYBOARD` |
| 按键检测 | `InputConstants.isKeyDown(Window, int)` | `InputConstants.isKeyDown(int)` |
| 打开链接 | `Util.getPlatform().openUri(String)` | `Blaze3D.openUri(URI)` |
| 窗口后端 | GLFW 键码 | SDL（代码统一使用 `InputConstants.KEY_*`） |

---

## 5. 常用任务

| 命令 | 作用 |
| --- | --- |
| `./gradlew buildAll` | 构建所有支持版本 |
| `./gradlew :26.2:build` | 只构建 26.2 |
| `./gradlew :26.3:build` | 只构建 26.3 |
| `./gradlew :26.2:runClient` | 用 26.2 启动客户端 |
| `./gradlew :26.3:runClient` | 用 26.3 启动客户端 |
| `./gradlew stonecutterSwitchTo26.2` | 切换活动版本到 26.2 |
| `./gradlew stonecutterSwitchTo26.3` | 切换活动版本到 26.3 |
| `./gradlew stonecutterIdea` | 生成 IntelliJ 版本切换运行配置 |

运行目录统一为根目录的 `run/`，由 `build.gradle` 中的
`runConfigs.all { runDirectory = rootProject.file('run') }` 指定。

> 根项目没有 `runClient`：运行任务只存在于版本子项目中（`:26.2:runClient`、`:26.3:runClient`）。
> 不建议在根项目用 `dependsOn` 做 `runClient` 别名，因为 Gradle 的 `--args` / `--debug-jvm`
> 只对 `JavaExec` 任务生效，别名会让这些参数直接报 `Unknown command-line option`。

---

## 6. 新增/升级依赖

1. 修改 `stonecutter.properties.toml` 对应版本表：
   - `deps.fabric_api`
   - `deps.modmenu`
   - `mod.mc_compat`
2. 若所有版本共用，则修改文件顶层的 `deps.fabric_loader`。
3. 执行 `./gradlew buildAll` 验证两个版本。

Minecraft 版本号本身来自 `settings.gradle` 的 `versions` 列表，`build.gradle` 会自动使用
`sc.current.version`，无需再维护 `minecraft_version`。

---

## 7. 新增一个 Minecraft 版本

以新增 `26.4` 为例：

1. 在 `settings.gradle` 的 `versions` 中加入 `'26.4'`。
2. 在 `stonecutter.properties.toml` 中添加：

   ```toml
   ["26.4"]
   mod.mc_compat = "~26.4"
   deps.fabric_api = "<对应版本>"
   deps.modmenu = "<对应版本>"
   ```

3. 如果新版本有 API 改名，在 `stonecutter.gradle` 的 `replacements` 中补充规则，或使用
   `//? if ...` 条件代码。
4. 用 `./gradlew stonecutterSwitchTo26.4` 切换活动版本，修正编译错误后切回 26.2。
5. 执行 `./gradlew buildAll` 验证全部版本。

---

## 8. 故障排查

- **改了源码但某个版本没更新**：执行 `./gradlew :<版本>:clean buildAll`。
- **活动版本编译报旧类名不存在**：说明 `src/` 不是当前活动版本的写法。切到目标版本
  （`stonecutterSwitchTo<版本>`）后再修改。
- **切换版本后出现大量差异**：确认切换命令执行完成，并且没有同时手动修改 `versions/`
  下的生成文件。
- **Gradle 配置缓存异常**：执行 `./gradlew --stop` 后重试，或临时加 `--no-configuration-cache`。
- **IDE 找不到 `runClient`**：使用 `:26.2:runClient` / `:26.3:runClient`，或执行
  `./gradlew stonecutterIdea` 生成运行配置。

---

## 9. 文件索引

| 文件 | 说明 |
| --- | --- |
| `settings.gradle` | Stonecutter 插件、版本节点、仓库 |
| `stonecutter.gradle` | 活动版本、版本间替换、`buildAll` |
| `stonecutter.properties.toml` | mod 元数据与每个版本的依赖 |
| `build.gradle` | 所有版本共用的 Loom/Java/资源处理逻辑 |
| `gradle.properties` | Gradle 参数与 Loom 版本 |
| `src/main/resources/fabric.mod.json` | 带 `${version}` / `${minecraft}` / `${loader}` 占位符 |
| `.github/workflows/build.yml` | CI 双版本构建与产物上传 |
