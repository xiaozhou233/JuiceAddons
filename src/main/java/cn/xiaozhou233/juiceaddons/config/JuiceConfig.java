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

@Environment(EnvType.CLIENT)
public final class JuiceConfig {
    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();
    private static final Path FILE = FabricLoader.getInstance()
            .getConfigDir()
            .resolve("juiceaddons.json");

    private static JuiceConfig instance;

    public ModulesConfig modules = new ModulesConfig();

    public Hunting hunting = new Hunting();

    public Ender ender = new Ender();

    public Fishing fishing = new Fishing();

    public GuiConfig gui = new GuiConfig();

    public JuiceConfig() {
    }

    public static JuiceConfig get() {
        if (instance == null) {
            load();
        }
        return instance;
    }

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
        instance.normalize();
    }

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

    private void normalize() {
        if (this.modules == null) {
            this.modules = new ModulesConfig();
        }
        if (this.hunting == null) {
            this.hunting = new Hunting();
        }
        if (this.ender == null) {
            this.ender = new Ender();
        }
        if (this.fishing == null) {
            this.fishing = new Fishing();
        }
        if (this.gui == null) {
            this.gui = new GuiConfig();
        }

        this.modules.normalize();
        this.gui.normalize();
    }
}
