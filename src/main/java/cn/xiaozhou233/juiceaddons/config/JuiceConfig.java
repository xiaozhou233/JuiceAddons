package cn.xiaozhou233.juiceaddons.config;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Top level configuration, persisted as {@code config/juiceaddons.json}.
 * <p>
 * The whole file is read and written with Gson; there is no config library in
 * between, the ClickGUI is the only editor. Existing files keep working because
 * the JSON keys ({@code hunting}, {@code ender}, {@code fishing}) did not change.
 */
@Environment(EnvType.CLIENT)
public final class JuiceConfig {
    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();
    private static final Path FILE = FabricLoader.getInstance()
            .getConfigDir()
            .resolve("juiceaddons.json");
    /** Bumped when the saved layout needs a one-time migration. */
    private static final int CONFIG_VERSION = 1;

    private static JuiceConfig instance;

    public int version = 0;

    public Hunting hunting = new Hunting();

    public Ender ender = new Ender();

    public Fishing fishing = new Fishing();

    public Hud hud = new Hud();

    public GuiConfig gui = new GuiConfig();

    public JuiceConfig() {
    }

    /** Returns the live config, loading it on first access. */
    public static JuiceConfig get() {
        if (instance == null) {
            load();
        }
        return instance;
    }

    /** Reads the config file. A broken file falls back to defaults instead of crashing. */
    public static void load() {
        JuiceConfig loaded = null;

        if (Files.exists(FILE)) {
            try (Reader reader = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
                loaded = GSON.fromJson(reader, JuiceConfig.class);
            } catch (Exception exception) {
                JuiceAddons.LOGGER.error("Failed to read {}, using defaults", FILE, exception);
            }
        }

        instance = loaded == null ? new JuiceConfig() : loaded;
        if (instance.normalize()) {
            save();
        }
    }

    /** Writes the config atomically (temp file + move) so a crash cannot truncate it. */
    public static void save() {
        JuiceConfig config = get();
        config.normalize();

        try {
            Files.createDirectories(FILE.getParent());
            Path temp = FILE.resolveSibling(FILE.getFileName() + ".tmp");

            try (Writer writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                GSON.toJson(config, writer);
            }

            try {
                Files.move(temp, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException | FileAlreadyExistsException ignored) {
                Files.move(temp, FILE, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception exception) {
            JuiceAddons.LOGGER.error("Failed to save {}", FILE, exception);
        }
    }

    /** Fills in everything Gson may have left null (hand edited or old files). */
    private boolean normalize() {
        if (this.hunting == null) {
            this.hunting = new Hunting();
        }
        if (this.ender == null) {
            this.ender = new Ender();
        }
        if (this.fishing == null) {
            this.fishing = new Fishing();
        }
        if (this.hud == null) {
            this.hud = new Hud();
        }
        if (this.gui == null) {
            this.gui = new GuiConfig();
        }
        this.gui.normalize();

        if (this.version < CONFIG_VERSION) {
            this.migrate();
            this.version = CONFIG_VERSION;
            return true;
        }
        return false;
    }

    /**
     * One-time migration from the separate Glow/Line modules to the merged
     * ESP modules. Sub-feature flags keep their old field names, so only the
     * master switches and the old module keybinds need moving.
     */
    private void migrate() {
        if (!this.hunting.shulkerEsp) {
            this.hunting.shulkerEsp = this.hunting.glowShulker || this.hunting.lineToShulker;
        }
        if (!this.ender.enderNodeEsp) {
            this.ender.enderNodeEsp = this.ender.glowEnderNode || this.ender.lineToEnderNode;
        }

        this.gui.mergeKeybind("ShulkerESP", "Glow Shulker", "Line to Shulker");
        this.gui.mergeKeybind("EnderNodeESP", "Glow EnderNode", "Line to EnderNode");
    }
}
