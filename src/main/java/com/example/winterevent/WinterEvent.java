
package com.example.winterevent;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Snow;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Random;
import java.util.Set;

public class WinterEvent extends JavaPlugin {

    private boolean enabled = true;
    private final Random random = new Random();

    private static final Set<Material> HEAT_BLOCKS = Set.of(
            Material.CAMPFIRE,
            Material.SOUL_CAMPFIRE,
            Material.FIRE,
            Material.SOUL_FIRE,
            Material.LAVA,
            Material.TORCH,
            Material.WALL_TORCH,
            Material.LANTERN,
            Material.SOUL_LANTERN
    );

    @Override
    public void onEnable() {
        saveDefaultConfig();
        enabled = getConfig().getBoolean("enabled", true);

        // 1. Частицы снега вокруг игроков (каждые 4 тика)
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (!enabled) return;

            for (Player player : Bukkit.getOnlinePlayers()) {
                spawnSnowAround(player);
            }
        }, 0L, 4L);

        // 2. Проверка температуры игроков (раз в секунду)
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (!enabled) return;

            for (Player player : Bukkit.getOnlinePlayers()) {
                checkTemperature(player);
            }
        }, 0L, 20L);

        // 3. Накопление снега (каждые 10 секунд)
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (!enabled) return;

            for (Player player : Bukkit.getOnlinePlayers()) {
                Location loc = player.getLocation();
                World world = loc.getWorld();

                if (world == null ||
                        world.getEnvironment() != World.Environment.NORMAL) {
                    continue;
                }

                // 8 случайных попыток накопления снега
                for (int i = 0; i < 8; i++) {
                    int x = loc.getBlockX() + random.nextInt(25) - 12;
                    int z = loc.getBlockZ() + random.nextInt(25) - 12;

                    accumulateSnow(world, x, z);
                }
            }
        }, 200L, 200L);

        getLogger().info("WinterEvent успешно запущен!");
    }

    // Снегопад вокруг игрока
    private void spawnSnowAround(Player player) {
        Location loc = player.getLocation();
        World world = loc.getWorld();

        if (world == null ||
                world.getEnvironment() != World.Environment.NORMAL) {
            return;
        }

        for (int i = 0; i < 35; i++) {
            double x = loc.getX() + (random.nextDouble() * 18 - 9);
            double y = loc.getY() + (random.nextDouble() * 10 - 1);
            double z = loc.getZ() + (random.nextDouble() * 18 - 9);

            int highestY = world.getHighestBlockYAt(
                    (int) Math.floor(x),
                    (int) Math.floor(z)
            );

            if (y >= highestY) {
                player.spawnParticle(
                        Particle.SNOWFLAKE,
                        x, y, z,
                        1,
                        0, -0.05, 0,
                        0.01
                );
            }
        }
    }

    // Постепенное накопление снега
    private void accumulateSnow(World world, int x, int z) {
        Block highest = world.getHighestBlockAt(x, z);

        // Если сверху уже есть снег, увеличиваем его толщину
        if (highest.getType() == Material.SNOW) {
            Snow snow = (Snow) highest.getBlockData();

            if (snow.getLayers() < 8) {
                snow.setLayers(snow.getLayers() + 1);
                highest.setBlockData(snow);
            }

            return;
        }

        // Проверяем поверхность
        if (!highest.getType().isSolid()) {
            return;
        }

        Block above = highest.getRelative(0, 1, 0);

        // Не заменяем существующие блоки
        if (!above.getType().isAir()) {
            return;
        }

        // Создаём первый слой снега
        above.setType(Material.SNOW);
    }

    // Проверка температуры и брони
    private void checkTemperature(Player player) {
        if (player.getGameMode() == GameMode.CREATIVE ||
                player.getGameMode() == GameMode.SPECTATOR) {
            return;
        }

        Location loc = player.getLocation();
        World world = loc.getWorld();

        if (world == null ||
                world.getEnvironment() != World.Environment.NORMAL) {
            return;
        }

        boolean underSky =
                world.getHighestBlockYAt(loc) <= loc.getBlockY();

        boolean nearHeat = isNearHeatSource(loc, 4);

        ItemStack[] armor =
                player.getInventory().getArmorContents();

        int leatherCount = 0;
        boolean hasColdArmor = false;

        for (ItemStack item : armor) {
            if (item == null || item.getType().isAir()) {
                continue;
            }

            String name = item.getType().name();

            if (name.startsWith("LEATHER_")) {
                leatherCount++;
            } else if (
                    name.startsWith("IRON_") ||
                    name.startsWith("GOLDEN_") ||
                    name.startsWith("CHAINMAIL_") ||
                    name.startsWith("DIAMOND_") ||
                    name.startsWith("NETHERITE_")
            ) {
                hasColdArmor = true;
            }
        }

        boolean fullLeather = leatherCount == 4;

        // Игрок под крышей или возле источника тепла
        if (nearHeat || !underSky) {
            int ticks = Math.max(
                    0,
                    player.getFreezeTicks() - 25
            );

            player.setFreezeTicks(ticks);

            if (nearHeat) {
                player.sendActionBar(
                        Component.text(
                                "☀ Вы согреваетесь",
                                NamedTextColor.GOLD
                        )
                );
            }

            return;
        }

        // Полный комплект кожаной брони
        if (fullLeather) {
            int ticks = Math.max(
                    0,
                    player.getFreezeTicks() - 20
            );

            player.setFreezeTicks(ticks);

            player.sendActionBar(
                    Component.text(
                            "✔ Кожаная броня защищает от холода",
                            NamedTextColor.GREEN
                    )
            );

            return;
        }

        // Замерзание
        int freezeAdd = hasColdArmor ? 35 : 20;

        int newFreeze = Math.min(
                200,
                player.getFreezeTicks() + freezeAdd
        );

        player.setFreezeTicks(newFreeze);

        if (hasColdArmor) {
            player.sendActionBar(
                    Component.text(
                            "❄ Металл/броня тянет холод! Наденьте кожаную броню!",
                            NamedTextColor.AQUA
                    )
            );
        } else {
            player.sendActionBar(
                    Component.text(
                            "❄ Вы замерзаете! Наденьте кожаную броню!",
                            NamedTextColor.BLUE
                    )
            );
        }
    }

    // Поиск источников тепла
    private boolean isNearHeatSource(Location loc, int radius) {
        World world = loc.getWorld();

        int bx = loc.getBlockX();
        int by = loc.getBlockY();
        int bz = loc.getBlockZ();

        for (int x = -radius; x <= radius; x++) {
            for (int y = -2; y <= 2; y++) {
                for (int z = -radius; z <= radius; z++) {
                    Block block = world.getBlockAt(
                            bx + x,
                            by + y,
                            bz + z
                    );

                    if (HEAT_BLOCKS.contains(block.getType())) {
                        return true;
                    }
                }
            }
        }

        return false;
    }

    // Команда /winter on и /winter off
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
                            "Нет прав.",
                            NamedTextColor.RED
                    )
            );

            return true;
        }

        if (args.length == 1 &&
                args[0].equalsIgnoreCase("on")) {

            enabled = true;
            getConfig().set("enabled", true);
            saveConfig();

            sender.sendMessage(
                    Component.text(
                            "Зимний ивент включён!",
                            NamedTextColor.AQUA
                    )
            );

            return true;
        }

        if (args.length == 1 &&
                args[0].equalsIgnoreCase("off")) {

            enabled = false;
            getConfig().set("enabled", false);
            saveConfig();

            sender.sendMessage(
                    Component.text(
                            "Зимний ивент выключен!",
                            NamedTextColor.GRAY
                    )
            );

            return true;
        }

        sender.sendMessage(
                Component.text(
                        "Использование: /winter <on|off>",
                        NamedTextColor.YELLOW
                )
        );

        return true;
    }
}

