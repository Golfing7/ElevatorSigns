package com.golfing8.elevatorsigns.config;

import java.lang.reflect.Field;
import org.bukkit.configuration.InvalidConfigurationException;
import java.io.IOException;
import com.golfing8.elevatorsigns.Color;
import org.bukkit.Bukkit;
import com.golfing8.elevatorsigns.config.annotation.Configurable;
import java.io.InputStream;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.InputStreamReader;
import java.io.File;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.Plugin;
import com.golfing8.elevatorsigns.signhandler.SignHandler;

/**
 * Manages our config and loads the variables from it through our @Configurable annotation.
 */
public class ConfigManager
{
    private final SignHandler mainClass;
    private final Plugin plugin;
    private final FileConfiguration defConfig;
    private final FileConfiguration pluginConfig;
    private File pluginFile;

    public ConfigManager(SignHandler mainClass, Plugin plugin) {
        this.mainClass = mainClass;
        this.plugin = plugin;
        InputStream inputStream = this.getClass().getResourceAsStream("/config.yml");
        this.defConfig = YamlConfiguration.loadConfiguration(new InputStreamReader(inputStream));
        this.pluginFile = new File(plugin.getDataFolder(), "config.yml");
        this.pluginConfig = YamlConfiguration.loadConfiguration(this.pluginFile);
    }

    public void reloadConfig() {
        try {
            this.pluginConfig.load(this.pluginFile);
        }
        catch (IOException | InvalidConfigurationException ex) {
            this.plugin.saveDefaultConfig();
            this.pluginFile = new File(this.plugin.getDataFolder(), "config.yml");
            try {
                this.pluginConfig.load(this.pluginFile);
            }
            catch (IOException | InvalidConfigurationException retryException) {
                this.plugin.getLogger().severe("Unable to load config.yml: " + retryException.getMessage());
                return;
            }
        }

        boolean needSave = false;
        for (Field field : this.mainClass.getClass().getSuperclass().getDeclaredFields()) {
            if (!field.isAnnotationPresent(Configurable.class)) {
                continue;
            }
            field.setAccessible(true);
            Configurable configurable = field.getAnnotation(Configurable.class);
            String name = configurable.name().equals("") ? field.getName() : configurable.name();
            String path = (configurable.path().endsWith(".") || configurable.path().length() == 0) ? configurable.path() : (configurable.path() + ".");
            String configPath = path + name;
            try {
                if (!this.pluginConfig.contains(configPath)) {
                    throw new IllegalArgumentException();
                }
                field.set(this.mainClass, this.pluginConfig.get(configPath));
            }
            catch (NullPointerException | IllegalAccessException | IllegalArgumentException e) {
                Object value = this.defConfig.get(configPath);
                try {
                    field.set(this.mainClass, value);
                }
                catch (IllegalAccessException | IllegalArgumentException ignored) {}
                if (value != null) {
                    this.pluginConfig.set(configPath, value);
                    needSave = true;
                }
                Bukkit.getConsoleSender().sendMessage(Color.c(String.format("[%s] - Error setting " + field.getName() + " due to a config error! (Setting default value: " + value + ")", this.plugin.getName())));
            }
        }
        if (needSave) {
            try {
                this.pluginConfig.save(this.pluginFile);
            }
            catch (IOException ex) {
                this.plugin.getLogger().severe("Unable to save config.yml: " + ex.getMessage());
            }
        }
    }
}
