
package com.example.winterevent;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Snow;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public class WinterEvent extends JavaPlugin implements CommandExecutor {

    private boolean enabled;

    private int snowChunkCursor = 0;

    private final Set<UUID> coldSlowPlayers = new HashSet<>();
    private final Set<UUID> darknessPlayers = new HashSet<>();

    private static final Set<Material> HEAT_BLOCKS = EnumSet.of(
            Material.CAMPFIRE,
            Material.SOUL_CAMPFIRE,
            Material.FIRE,
            Material.SOUL_FIRE,
            Material.LAVA,
            Material.TORCH,
            Material.WALL_TORCH,
            Material.SOUL_TORCH,
            Material.SOUL_WALL_TORCH,
            Material.LANTERN,
            Material.SOUL_LANTERN
    );

    private static final Set<Material> HEAVY_ARMOR = EnumSet.of(
            Material.IRON_HELMET,
            Material.IRON_CHESTPLATE,
            Material.IRON_LEGGINGS,
            Material.IRON_BOOTS,

            Material.GOLDEN_HELMET,
            Material.GOLDEN_CHESTPLATE,
            Material.GOLDEN_LEGGINGS,
            Material.GOLDEN_BOOTS,

            Material.CHAINMAIL_HELMET,
            Material.CHAINMAIL_CHESTPLATE,
            Material.CHAINMAIL_LEGGINGS,
            Material.CHAINMAIL_BOOTS,

            Material.DIAMOND_HELMET,
            Material.DIAMOND_CHESTPLATE,
            Material.DIAMOND_LEGGINGS,
            Material.DIAMOND_BOOTS,

            Material.NETHERITE_HELMET,
            Material.NETHERITE_CHESTPLATE,
            Material.NETHERITE_LEGGINGS,
            Material.NETHERITE_BOOTS
    );

    @Override
    public void onEnable() {
        saveDefaultConfig();

        enabled = getConfig().getBoolean("enabled", true);

        getCommand("winter").setExecutor(this);

        // Накопление снега: каждые 10 секунд.
        Bukkit.getScheduler().runTaskTimer(
                this,
                () -> {
                    if (enabled) {
                        processSnowAccumulation();
                    }
                },
                200L,
                200L
        );

        // Частицы снега: каждые полсекунды.
        Bukkit.getScheduler().runTaskTimer(
                this,
                () -> {
                    if (enabled) {
                        processSnowParticles();
                    }
                },
                10L,
                10L
        );

        // Проверка температуры и ночной видимости.
        Bukkit.getScheduler().runTaskTimer(
                this,
                () -> {
                    if (enabled) {
                        for (Player player : Bukkit.getOnlinePlayers()) {
                            checkPlayerTemperature(player);
                            checkNightVisibility(player);
                        }
                    }
                },
                20L,
                20L
        );

        getLogger().info("WinterEvent включён!");
    }

    @Override
    public void onDisable() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            removeColdEffect(player);
            removeDarkness(player);
        }
    }

    // =====================================================
    // ЗАГРУЖЕННЫЕ ЧАНКИ
    // =====================================================

    private List<Chunk> getLoadedNormalChunks() {
        List<Chunk> chunks = new ArrayList<>();

        for (World world : Bukkit.getWorlds()) {
            if (world.getEnvironment() != World.Environment.NORMAL) {
                continue;
            }

            for (Chunk chunk : world.getLoadedChunks()) {
                chunks.add(chunk);
            }
        }

        return chunks;
    }

    // =====================================================
    // НАКОПЛЕНИЕ СНЕГА
    // =====================================================

    private void processSnowAccumulation() {
        List<Chunk> chunks = getLoadedNormalChunks();

        if (chunks.isEmpty()) {
            return;
        }

        int amount = Math.min(16, chunks.size());

        for (int i = 0; i < amount; i++) {

            if (snowChunkCursor >= chunks.size()) {
                snowChunkCursor = 0;
            }

            Chunk chunk = chunks.get(snowChunkCursor);

            snowChunkCursor++;

            World world = chunk.getWorld();

            for (int attempt = 0; attempt < 2; attempt++) {

                int x = (chunk.getX() << 4)
                        + ThreadLocalRandom.current().nextInt(16);

                int z = (chunk.getZ() << 4)
                        + ThreadLocalRandom.current().nextInt(16);

                accumulateSnow(world, x, z);
            }
        }
    }

    private void accumulateSnow(World world, int x, int z) {

        Block highest = world.getHighestBlockAt(x, z);
        Material type = highest.getType();

        if (type == Material.SNOW) {

            Snow snow = (Snow) highest.getBlockData();

            if (snow.getLayers() < 8) {
                snow.setLayers(snow.getLayers() + 1);
                highest.setBlockData(snow);
            }

        } else if (type.isSolid()) {

            Block above = highest.getRelative(0, 1, 0);

            if (above.getType() == Material.AIR) {
                above.setType(Material.SNOW);
            }
        }
    }

    // =====================================================
    // СНЕГОПАД И МЕТЕЛЬ
    // =====================================================

    private void processSnowParticles() {

        ThreadLocalRandom random = ThreadLocalRandom.current();

        for (Player player : Bukkit.getOnlinePlayers()) {

            if (player.getWorld().getEnvironment()
                    != World.Environment.NORMAL) {
                continue;
            }

            World world = player.getWorld();

            long time = world.getTime();

            boolean night = time >= 13000 && time <= 23000;

            int particleCount;

            if (night) {
                // Обычная ночная метель.
                particleCount = 70;

                // Периодические сильные порывы ветра.
                if (random.nextInt(5) == 0) {
                    particleCount = 130;
                }

            } else {
                // Днём снег значительно слабее.
                particleCount = 15;
            }

            Location location = player.getLocation().clone();

            location.add(
                    0,
                    3,
                    0
            );

            double spreadX = night ? 9.0 : 6.0;
            double spreadY = night ? 5.0 : 3.0;
            double spreadZ = night ? 9.0 : 6.0;

            double speed = night ? 0.06 : 0.02;

            player.spawnParticle(
                    Particle.SNOWFLAKE,
                    location,
                    particleCount,
                    spreadX,
                    spreadY,
                    spreadZ,
                    speed
            );
        }
    }

    // =====================================================
    // НОЧНАЯ ВИДИМОСТЬ
    // =====================================================

    private void checkNightVisibility(Player player) {

        if (player.getGameMode() == GameMode.CREATIVE
                || player.getGameMode() == GameMode.SPECTATOR) {

            removeDarkness(player);
            return;
        }

        World world = player.getWorld();

        if (world.getEnvironment() != World.Environment.NORMAL) {
            removeDarkness(player);
            return;
        }

        long time = world.getTime();

        boolean night = time >= 13000 && time <= 23000;

        if (!night) {
            removeDarkness(player);
            return;
        }

        // Факел или фонарь в любой руке.
        boolean hasHandLight = hasLightItem(player);

        // Уровень освещения непосредственно возле игрока.
        int lightLevel = player.getLocation()
                .getBlock()
                .getLightLevel();

        // Если есть свет — убираем темноту.
        if (hasHandLight || lightLevel >= 8) {
            removeDarkness(player);
            return;
        }

        // Эффект длится 5 секунд.
        // Проверка происходит раз в секунду,
        // поэтому Darkness не должен мигать.
        player.addPotionEffect(
                new PotionEffect(
                        PotionEffectType.DARKNESS,
                        100,
                        0,
                        true,
                        false,
                        false
                ),
                true
        );

        darknessPlayers.add(player.getUniqueId());
    }

    private boolean hasLightItem(Player player) {

        ItemStack mainHand = player.getInventory().getItemInMainHand();
        ItemStack offHand = player.getInventory().getItemInOffHand();

        return isLightItem(mainHand.getType())
                || isLightItem(offHand.getType());
    }

    private boolean isLightItem(Material material) {

        return material == Material.TORCH
                || material == Material.SOUL_TORCH
                || material == Material.LANTERN
                || material == Material.SOUL_LANTERN;
    }

    private void removeDarkness(Player player) {

        if (darknessPlayers.remove(player.getUniqueId())) {
            player.removePotionEffect(PotionEffectType.DARKNESS);
        }
    }

    // =====================================================
    // СИСТЕМА ЗАМЕРЗАНИЯ
    // =====================================================

    private void checkPlayerTemperature(Player player) {

        if (player.getGameMode() == GameMode.CREATIVE
                || player.getGameMode() == GameMode.SPECTATOR) {

            removeColdEffect(player);

            sendTemperatureStatus(
                    player,
                    "Вы защищены от холода",
                    NamedTextColor.GREEN
            );

            return;
        }

        World world = player.getWorld();

        if (world.getEnvironment() != World.Environment.NORMAL) {

            removeColdEffect(player);

            sendTemperatureStatus(
                    player,
                    "Холод здесь не действует",
                    NamedTextColor.GREEN
            );

            return;
        }

        Location location = player.getLocation();

        int highestY = world.getHighestBlockYAt(location);

        boolean outdoors = highestY <= location.getBlockY();

        if (!outdoors) {

            reduceFreeze(player);
            removeColdEffect(player);

            sendTemperatureStatus(
                    player,
                    "Вы находитесь в укрытии",
                    NamedTextColor.GREEN
            );

            return;
        }

        if (hasFullLeatherArmor(player)) {

            reduceFreeze(player);
            removeColdEffect(player);

            sendTemperatureStatus(
                    player,
                    "Кожаная броня защищает от холода",
                    NamedTextColor.GREEN
            );

            return;
        }

        if (isNearHeat(player)) {

            reduceFreeze(player);
            removeColdEffect(player);

            sendTemperatureStatus(
                    player,
                    "Вы согреваетесь возле источника тепла",
                    NamedTextColor.GOLD
            );

            return;
        }

        int freezeIncrease = hasHeavyArmor(player) ? 35 : 20;

        player.setFreezeTicks(
                Math.min(
                        player.getMaxFreezeTicks(),
                        player.getFreezeTicks() + freezeIncrease
                )
        );

        applyColdEffect(player);

        double percentage = (double) player.getFreezeTicks()
                / player.getMaxFreezeTicks();

        if (percentage >= 0.90) {

            sendTemperatureStatus(
                    player,
                    "Критическое переохлаждение!",
                    NamedTextColor.RED
            );

        } else if (percentage >= 0.70) {

            sendTemperatureStatus(
                    player,
                    "Вы сильно замерзаете! Скорость снижена",
                    NamedTextColor.RED
            );

        } else if (percentage >= 0.40) {

            sendTemperatureStatus(
                    player,
                    "Вы начинаете замерзать...",
                    NamedTextColor.GOLD
            );

        } else {

            sendTemperatureStatus(
                    player,
                    "Вам холодно. Найдите источник тепла!",
                    NamedTextColor.AQUA
            );
        }
    }

    private void applyColdEffect(Player player) {

        double percentage = (double) player.getFreezeTicks()
                / player.getMaxFreezeTicks();

        if (percentage >= 0.90) {

            applySlowness(player, 2);

        } else if (percentage >= 0.70) {

            applySlowness(player, 1);

        } else if (percentage >= 0.40) {

            applySlowness(player, 0);

        } else {

            removeColdEffect(player);
        }
    }

    private void applySlowness(Player player, int amplifier) {

        PotionEffect effect = new PotionEffect(
                PotionEffectType.SLOWNESS,
                60,
                amplifier,
                true,
                false,
                true
        );

        player.addPotionEffect(effect, true);

        coldSlowPlayers.add(player.getUniqueId());
    }

    private void removeColdEffect(Player player) {

        if (coldSlowPlayers.remove(player.getUniqueId())) {
            player.removePotionEffect(PotionEffectType.SLOWNESS);
        }
    }

    private void reduceFreeze(Player player) {

        player.setFreezeTicks(
                Math.max(0, player.getFreezeTicks() - 40)
        );
    }

    // =====================================================
    // СООБЩЕНИЯ ACTIONBAR
    // =====================================================

    private void sendTemperatureStatus(
            Player player,
            String message,
            NamedTextColor color
    ) {

        player.sendActionBar(
                Component.text(message, color)
        );
    }

    // =====================================================
    // БРОНЯ
    // =====================================================

    private boolean hasFullLeatherArmor(Player player) {

        ItemStack[] armor = player.getInventory().getArmorContents();

        if (armor.length < 4) {
            return false;
        }

        for (ItemStack item : armor) {

            if (item == null
                    || !item.getType().name().startsWith("LEATHER_")) {
                return false;
            }
        }

        return true;
    }

    private boolean hasHeavyArmor(Player player) {

        for (ItemStack item : player.getInventory().getArmorContents()) {

            if (item != null && HEAVY_ARMOR.contains(item.getType())) {
                return true;
            }
        }

        return false;
    }

    // =====================================================
    // ИСТОЧНИКИ ТЕПЛА
    // =====================================================

    private boolean isNearHeat(Player player) {

        Location location = player.getLocation();

        World world = player.getWorld();

        int x = location.getBlockX();
        int y = location.getBlockY();
        int z = location.getBlockZ();

        for (int dx = -4; dx <= 4; dx++) {
            for (int dy = -4; dy <= 4; dy++) {
                for (int dz = -4; dz <= 4; dz++) {

                    Material type = world.getBlockAt(
                            x + dx,
                            y + dy,
                            z + dz
                    ).getType();

                    if (HEAT_BLOCKS.contains(type)) {
                        return true;
                    }
                }
            }
        }

        return false;
    }

    // =====================================================
    // КОМАНДЫ
    // =====================================================

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {

        if (!sender.hasPermission("winterevent.admin")) {

            sender.sendMessage(
                    Component.text(
                            "У тебя нет прав!",
                            NamedTextColor.RED
                    )
            );

            return true;
        }

        if (args.length == 0) {

            sender.sendMessage(
                    Component.text(
                            "Использование: /winter <on|off>",
                            NamedTextColor.YELLOW
                    )
            );

            return true;
        }

        if (args[0].equalsIgnoreCase("on")) {

            enabled = true;

            getConfig().set("enabled", true);
            saveConfig();

            sender.sendMessage(
                    Component.text(
                            "Зимнее событие включено!",
                            NamedTextColor.GREEN
                    )
            );

            return true;
        }

        if (args[0].equalsIgnoreCase("off")) {

            enabled = false;

            getConfig().set("enabled", false);
            saveConfig();

            for (Player player : Bukkit.getOnlinePlayers()) {
                removeColdEffect(player);
                removeDarkness(player);
            }

            sender.sendMessage(
                    Component.text(
                            "Зимнее событие выключено!",
                            NamedTextColor.RED
                    )
            );

            return true;
        }

        return true;
    }
}



