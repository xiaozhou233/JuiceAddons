# JuiceAddons

## Setup

For setup instructions, please see the [Fabric Documentation page](https://docs.fabricmc.net/develop/getting-started/creating-a-project#setting-up) related to the IDE that you are using.

## Building

The mod targets Minecraft **26.2** and **26.3** from a single source tree using
[Stonecutter](https://stonecutter.kikugie.dev/). The default development version is **26.2**;
version-specific dependencies live in `stonecutter.properties.toml`.

```bash
# Build both versions (jars are written to versions/<mc-version>/build/libs/)
./gradlew buildAll

# Build a single version
./gradlew :26.2:build
./gradlew :26.3:build

# Switch the active development version (default: 26.2)
./gradlew stonecutterSwitchTo26.2
./gradlew stonecutterSwitchTo26.3
```

## Usage

- Press `` ` `` to open the ClickGUI (also available from Mod Menu and `/juiceaddons`).
- Left click a module to toggle it, right click (or the arrow) to expand its settings.
- Number settings are text fields: click one, type a value, then Enter (ESC cancels).
- Click the keybind chip on the right of a row, then press a key to bind it; ESC clears it.
- Use the search bar to filter modules; ESC leaves the search field first.
- `HUD Editor` (top right) lets you drag the DynamicIsland / FishTimer pills into place; right click resets one.

## Documentation

- [多版本构建](docs/building.md) — Stonecutter 同时构建 26.2 / 26.3、版本切换、条件代码与 API 差异。
- [多版本开发指南](docs/multiversion-guide.md) — 默认 26.2 下日常怎么写代码、处理版本差异、提交前检查。
- [Pathfinding](docs/pathfinding.md) — D* Lite / Theta* search, unloaded-chunk estimation, debug rendering, auto-walk with `/ja walk`, and the public API.

## License

This template is available under the CC0 license. Feel free to learn from it and incorporate it in your own projects.
