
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public class WinterEvent extends JavaPlugin implements CommandExecutor {

    private boolean enabled;

    // Игроки, которые отключили снежные частицы только для себя.
    private final Set<UUID> snowParticlesDisabledPlayers = new HashSet<>();

    private int snowChunkCursor = 0;

    private final Set<UUID> coldSlowPlayers = new HashSet<>();
    private final Set<UUID> darknessPlayers = new HashSet<>();
    private final Set<UUID> coldNauseaPlayers = new HashSet<>();

    private final Map<UUID, Integer> coldLevels = new HashMap<>();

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

    // =====================================================
    // ЗАПУСК
    // =====================================================

    @Override
    public void onEnable() {

        saveDefaultConfig();

        enabled = getConfig().getBoolean("enabled", true);

        if (getCommand("winter") != null) {
            getCommand("winter").setExecutor(this);
        } else {
            getLogger().severe("Команда winter отсутствует в plugin.yml!");
        }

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

        // Проверка погоды каждые 10 секунд.
        Bukkit.getScheduler().runTaskTimer(
                this,
                this::disableVanillaWeather,
                1L,
                200L
        );
    }

    @Override
    public void onDisable() {

        for (Player player : Bukkit.getOnlinePlayers()) {
            resetCold(player);
            removeDarkness(player);
        }

        coldLevels.clear();
        coldSlowPlayers.clear();
        coldNauseaPlayers.clear();
        darknessPlayers.clear();
        snowParticlesDisabledPlayers.clear();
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

            // Частицы отключены только для этого игрока.
            if (snowParticlesDisabledPlayers.contains(player.getUniqueId())) {
                continue;
            }

            if (player.getWorld().getEnvironment()
                    != World.Environment.NORMAL) {
                continue;
            }

            World world = player.getWorld();

            long time = world.getTime();

            boolean night = time >= 13000 && time <= 23000;

            int particleCount;

            if (night) {

                particleCount = 70;

                if (random.nextInt(5) == 0) {
                    particleCount = 130;
                }

            } else {

                particleCount = 15;
            }

            Location location = player.getLocation().clone();

            location.add(0, 3, 0);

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

        boolean hasHandLight = hasLightItem(player);

        int lightLevel = player.getLocation()
                .getBlock()
                .getLightLevel();

        if (hasHandLight || lightLevel >= 8) {
            removeDarkness(player);
            return;
        }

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
    // СИСТЕМА ПЕРЕОХЛАЖДЕНИЯ
    // =====================================================

    // Полностью отключает дождь и грозу в обычном мире.
    private void disableVanillaWeather() {
        for (World world : Bukkit.getWorlds()) {
            if (world.getEnvironment() != World.Environment.NORMAL) {
                continue;
            }

            world.setStorm(false);
            world.setThundering(false);

            // Устанавливаем максимально длительную ясную погоду.
            world.setWeatherDuration(Integer.MAX_VALUE);
            world.setThunderDuration(Integer.MAX_VALUE);
        }
    }

    private void checkPlayerTemperature(Player player) {

        UUID uuid = player.getUniqueId();

        if (player.getGameMode() == GameMode.CREATIVE
                || player.getGameMode() == GameMode.SPECTATOR) {

            resetCold(player);

            sendTemperatureStatus(
                    player,
                    "Вы защищены от холода",
                    NamedTextColor.GREEN
            );

            return;
        }

        World world = player.getWorld();

        if (world.getEnvironment() != World.Environment.NORMAL) {

            resetCold(player);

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

        // Укрытие.
        if (!outdoors) {

            warmPlayer(player, 5, 8);

            sendTemperatureStatus(
                    player,
                    "Вы находитесь в укрытии",
                    NamedTextColor.GREEN
            );

            return;
        }

        // Полный кожаный комплект.
        if (hasFullLeatherArmor(player)) {

            warmPlayer(player, 5, 8);

            sendTemperatureStatus(
                    player,
                    "Кожаная броня защищает от холода",
                    NamedTextColor.GREEN
            );

            return;
        }

        // Источник тепла.
        if (isNearHeat(player)) {

            warmPlayer(player, 8, 12);

            sendTemperatureStatus(
                    player,
                    "Вы согреваетесь возле источника тепла",
                    NamedTextColor.GOLD
            );

            return;
        }

        long time = world.getTime();

        boolean night = time >= 13000 && time <= 23000;
        boolean storm = world.hasStorm();

        boolean heavyArmor = hasHeavyArmor(player);

        // Накопление собственной шкалы холода.
        int increase = night ? 3 : 2;

        if (storm) {
            increase += 1;
        }

        if (heavyArmor) {
            increase += 1;
        }

        int cold = coldLevels.getOrDefault(uuid, 0);

        cold = Math.min(100, cold + increase);

        coldLevels.put(uuid, cold);

        // Ванильное замерзание: иней на экране.
        int freezeIncrease = heavyArmor ? 7 : 4;

        player.setFreezeTicks(
                Math.min(
                        player.getMaxFreezeTicks(),
                        player.getFreezeTicks() + freezeIncrease
                )
        );

        applyColdEffect(player);

        // Статусы.
        if (cold >= 100) {

            sendTemperatureStatus(
                    player,
                    "КРИТИЧЕСКОЕ ПЕРЕОХЛАЖДЕНИЕ!",
                    NamedTextColor.RED
            );

        } else if (cold >= 75) {

            sendTemperatureStatus(
                    player,
                    "Сильное переохлаждение! " + cold + "%",
                    NamedTextColor.RED
            );

        } else if (cold >= 50) {

            sendTemperatureStatus(
                    player,
                    "Вы сильно замерзаете! " + cold + "%",
                    NamedTextColor.GOLD
            );

        } else if (cold >= 25) {

            sendTemperatureStatus(
                    player,
                    "Вы начинаете замерзать... " + cold + "%",
                    NamedTextColor.YELLOW
            );

        } else {

            sendTemperatureStatus(
                    player,
                    "Холодно. Температура тела: " + cold + "%",
                    NamedTextColor.AQUA
            );
        }
    }

    // =====================================================
    // СОГРЕВАНИЕ
    // =====================================================

    private void warmPlayer(
            Player player,
            int coldReduction,
            int freezeReduction
    ) {

        UUID uuid = player.getUniqueId();

        int cold = coldLevels.getOrDefault(uuid, 0);

        cold = Math.max(0, cold - coldReduction);

        coldLevels.put(uuid, cold);

        player.setFreezeTicks(
                Math.max(0, player.getFreezeTicks() - freezeReduction)
        );

        applyColdEffect(player);
    }

    // =====================================================
    // ОТРИЦАТЕЛЬНЫЕ ЭФФЕКТЫ
    // =====================================================

    private void applyColdEffect(Player player) {

        int cold = coldLevels.getOrDefault(
                player.getUniqueId(),
                0
        );

        if (cold >= 75) {

            applySlowness(player, 2);

            player.addPotionEffect(
                    new PotionEffect(
                            PotionEffectType.NAUSEA,
                            100,
                            0,
                            true,
                            false,
                            false
                    ),
                    true
            );

            coldNauseaPlayers.add(player.getUniqueId());

        } else if (cold >= 50) {

            applySlowness(player, 1);
            removeColdNausea(player);

        } else if (cold >= 25) {

            applySlowness(player, 0);
            removeColdNausea(player);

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

        removeColdNausea(player);
    }

    private void removeColdNausea(Player player) {

        if (coldNauseaPlayers.remove(player.getUniqueId())) {
            player.removePotionEffect(PotionEffectType.NAUSEA);
        }
    }

    private void resetCold(Player player) {

        coldLevels.remove(player.getUniqueId());

        removeColdEffect(player);

        player.setFreezeTicks(0);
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

        // Персональные команды частиц доступны всем игрокам.
        if (args.length == 2
                && args[0].equalsIgnoreCase("particles")) {

            if (!(sender instanceof Player player)) {
                sender.sendMessage(
                        Component.text(
                                "Эту команду может использовать только игрок.",
                                NamedTextColor.RED
                        )
                );
                return true;
            }

            if (args[1].equalsIgnoreCase("on")) {

                snowParticlesDisabledPlayers.remove(player.getUniqueId());

                player.sendMessage(
                        Component.text(
                                "Снежные частицы включены!",
                                NamedTextColor.GREEN
                        )
                );

                return true;
            }

            if (args[1].equalsIgnoreCase("off")) {

                snowParticlesDisabledPlayers.add(player.getUniqueId());

                player.sendMessage(
                        Component.text(
                                "Снежные частицы отключены только для вас!",
                                NamedTextColor.RED
                        )
                );

                return true;
            }

            player.sendMessage(
                    Component.text(
                            "Использование: /winter particles <on|off>",
                            NamedTextColor.YELLOW
                    )
            );

            return true;
        }

        // Все остальные команды требуют права администратора.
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
                            "Использование: /winter <on|off|particles on|off>",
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
                resetCold(player);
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

        sender.sendMessage(
                Component.text(
                        "Использование: /winter <on|off|particles on|off>",
                        NamedTextColor.YELLOW
                )
        );

        return true;
    }
}
