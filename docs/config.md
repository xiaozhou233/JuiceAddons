# JuiceAddons 配置系统

JuiceAddons 使用 [YACL (Yet Another Config Lib)](https://modrinth.com/mod/yacl) 生成配置界面，并通过 ModMenu 打开。

配置按 **类别 (category)** 组织：每个类别是 `config/` 下的一个类，既保存自己的配置值，也负责生成界面里对应的一个标签页。

---

## 目录结构

```
src/main/java/cn/xiaozhou233/juiceaddons/
├── ModMenuIntegration.java      # 把配置界面接入 ModMenu
├── JuiceAddonsClient.java       # 客户端入口：启动时加载配置
└── config/
    ├── JuiceConfig.java         # 顶层配置：持有所有类别 + 生成完整界面
    └── General.java             # 一个类别：字段 + 该类别界面代码
```

数据流：

```
JuiceConfig.HANDLER  ──load()/save()──►  config/juiceaddons.json
      │
      └─ JuiceConfig.build()
             └─ General.build(defaults, config, builder)  ──►  YACL 界面
```

---

## 如何新增一个类别

下面以新增一个 `Render` 类别为例。

### 第 1 步：新建 `config/Render.java`

复制 `General.java`，改成自己的字段、类别名和控件：

```java
package cn.xiaozhou233.juiceaddons.config;

// imports 略

@Environment(EnvType.CLIENT)
public class Render {
    @SerialEntry
    public boolean customSky = false;

    @SerialEntry
    public int renderDistance = 12;

    public Render() {
    }

    public static void build(JuiceConfig defaults, JuiceConfig config,
                             YetAnotherConfigLib.Builder builder) {
        Render def = defaults.render;
        Render cfg = config.render;

        builder.category(ConfigCategory.createBuilder()
                .name(Component.literal("Render"))
                .option(Option.<Boolean>createBuilder()
                        .name(Component.literal("Custom sky"))
                        .description(OptionDescription.of(Component.literal("Enable the custom sky.")))
                        .binding(def.customSky, () -> cfg.customSky, v -> cfg.customSky = v)
                        .controller(BooleanControllerBuilder::create)
                        .build())
                .option(Option.<Integer>createBuilder()
                        .name(Component.literal("Render distance"))
                        .binding(def.renderDistance, () -> cfg.renderDistance, v -> cfg.renderDistance = v)
                        .controller(o -> IntegerSliderControllerBuilder.create(o).range(2, 32).step(1))
                        .build())
                .build());
    }
}
```

### 第 2 步：在 `JuiceConfig` 里声明一个字段

```java
@SerialEntry
public General general = new General();

@SerialEntry
public Render render = new Render();   // 新增
```

### 第 3 步：在 `JuiceConfig.build()` 里调用它

```java
public static YetAnotherConfigLib build() {
    return YetAnotherConfigLib.create(HANDLER, (defaults, config, builder) -> {
        builder.title(Component.literal("JuiceAddons"));

        General.build(defaults, config, builder);
        Render.build(defaults, config, builder);   // 新增

        return builder;
    });
}
```

完成后 `config/juiceaddons.json` 会自动多出 `render` 段：

```json
{
  "general": { "...": "..." },
  "render": {
    "customSky": false,
    "renderDistance": 12
  }
}
```

---

## `build()` 方法说明

```java
public static void build(JuiceConfig defaults, JuiceConfig config, YetAnotherConfigLib.Builder builder)
```

| 参数 | 含义 |
| --- | --- |
| `defaults` | 一份「全默认」实例，用于界面里的「重置为默认」。取自己的子配置：`defaults.render`。 |
| `config` | 正在被编辑的实时代理实例，控件的 setter 直接写它的字段。 |
| `builder` | 需要往里 `builder.category(...)` 追加本类别的标签页。 |

> 每个类别是 YACL 的一个 **独立标签页**（`ConfigCategory`）。类别内控件太多时，可用 `OptionGroup` 再分组（见下文）。

---

## 常用控件

所有 `Option` 都是同一套写法：

```java
Option.<类型>createBuilder()
      .name(Component.literal("控件名"))
      .description(OptionDescription.of(Component.literal("悬浮说明（可选）")))
      .binding(默认值, () -> 当前值, v -> 当前值 = v)
      .controller(/* 见下表 */)
      .build()
```

| Java 类型 | Controller | 说明 |
| --- | --- | --- |
| `Boolean` | `BooleanControllerBuilder::create` | 开关 |
| `Integer` | `IntegerSliderControllerBuilder.create(o).range(1, 100).step(1)` | 整数滑块 |
| `Integer` | `IntegerFieldControllerBuilder::create` | 整数输入框 |
| `Double` | `DoubleSliderControllerBuilder.create(o).range(0.0, 5.0).step(0.1)` | 浮点滑块 |
| `Double` | `DoubleFieldControllerBuilder::create` | 浮点输入框 |
| `Float` | `FloatSliderControllerBuilder.create(o).range(...).step(...)` | 同上 |
| `Long` | `LongSliderControllerBuilder` / `LongFieldControllerBuilder` | 同上 |
| `String` | `StringControllerBuilder::create` | 单行文本 |
| `String` | `DropdownStringControllerBuilder.create(o).values("A", "B")` | 下拉选择 |
| 枚举 `E` | `EnumDropdownControllerBuilder.create(o)` | 枚举下拉 |
| 枚举 `E` | `EnumControllerBuilder.create(o)` | 枚举左右切换 |
| 颜色 | `ColorControllerBuilder::create` | 颜色选择器 |
| 物品 | `ItemControllerBuilder::create` | 物品选择 |

非 Option 的特殊元素：

```java
// 纯文字标签
LabelOption.create(Component.literal("这是一行说明"))

// 按钮
ButtonOption.createBuilder()
        .name(Component.literal("打印配置"))
        .text(Component.literal("点我"))                  // 按钮上显示的文字
        .action((screen, option) -> { /* 点击逻辑 */ })    // BiConsumer<YACLScreen, ButtonOption>
        .build()
```

### 用 OptionGroup 在类别内分组

```java
builder.category(ConfigCategory.createBuilder()
        .name(Component.literal("Render"))
        .group(OptionGroup.createBuilder()
                .name(Component.literal("Sky"))
                .collapsed(false)      // 是否默认折叠
                .option(option1)
                .option(option2)
                .build())
        .option(option3)               // 也可以直接放在类别里
        .build());
```

### 让枚举显示得更好看

默认显示 `toString()`。实现 `NameableEnum` 可自定义显示名：

```java
public enum LogLevel implements NameableEnum {
    DEBUG, INFO, WARN, ERROR;

    @Override
    public Component getDisplayName() {
        String n = name();
        return Component.literal(n.charAt(0) + n.substring(1).toLowerCase());
    }
}
```

---

## 读取与保存

在代码里读取当前值：

```java
JuiceConfig cfg = JuiceConfig.HANDLER.instance();
if (cfg.general.enabled) {
    int max = cfg.general.maxItems;
}
```

- **保存**：界面上点「完成 / Done」时，YACL 会调用 `HANDLER.save()` 把实例写回 `config/juiceaddons.json`；点「取消」不写。
- **加载**：客户端启动时由 `JuiceAddonsClient.onInitializeClient()` 调用 `HANDLER.load()`。
- 手动改了 json，重启客户端即可生效。

---

## 常见问题

- **新增字段后旧 json 会怎样？** 缺失字段会用默认值补上，不会报错。
- **改字段名会怎样？** 旧 json 里的旧名对不上，新字段会回到默认值（相当于丢设置）。建议不要重命名，或自行做兼容。
- **`@SerialEntry` 是必须的吗？** 在**根配置类**（`JuiceConfig`）的字段上是必须的，YACL 靠它识别要序列化的字段；嵌套子对象（如 `General`）由 Gson 序列化，其字段上的 `@SerialEntry` 主要用于标注和可读性。
- **字段能用 `final` 吗？** 不能，序列化需要可写字段。
- **类别为什么是独立标签页？** 因为用 `builder.category(...)` 追加；想在类别内分块用 `OptionGroup`。
