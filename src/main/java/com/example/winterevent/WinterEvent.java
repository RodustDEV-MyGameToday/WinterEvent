
package com.example.winterevent;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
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
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public class WinterEvent extends JavaPlugin implements CommandExecutor {

    private boolean enabled;

    private int snowChunkCursor = 0;
    private int particleChunkCursor = 0;

    // Блоки, возле которых игрок согревается
    private static final Set<Material> HEAT_BLOCKS = EnumSet.of(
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

    // Материалы тяжёлой брони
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

        if (getCommand("winter") != null) {
            getCommand("winter").setExecutor(this);
        } else {
            getLogger().severe("Команда winter не найдена в plugin.yml!");
        }

        // Накопление снега во всех загруженных чанках.
        // Запускается каждые 10 секунд.
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (!enabled) {
                return;
            }

            processSnowAccumulation();

        }, 200L, 200L);

        // Частицы снегопада во всех загруженных чанках.
        // Запускается каждые 10 тиков.
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (!enabled) {
                return;
            }

            processSnowParticles();

        }, 10L, 10L);

        // Проверка температуры игроков каждую секунду.
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (!enabled) {
                return;
            }

            for (Player player : Bukkit.getOnlinePlayers()) {
                checkPlayerTemperature(player);
            }

        }, 20L, 20L);

        getLogger().info("WinterEvent включён!");
    }

    // =====================================================
    // СНЕГ ВО ВСЕХ ЗАГРУЖЕННЫХ ЧАНКАХ
    // =====================================================

    private List<Chunk> getLoadedNormalChunks() {
        List<Chunk> chunks = new ArrayList<>();

        for (World world : Bukkit.getWorlds()) {
            if (world.getEnvironment() != World.Environment.NORMAL) {
                continue;
            }

            // Получаем только уже загруженные чанки.
            // Новые чанки принудительно не загружаются.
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
            snowChunkCursor = 0;
            return;
        }

        if (snowChunkCursor >= chunks.size()) {
            snowChunkCursor = 0;
        }

        // За один запуск обрабатываем максимум 16 чанков.
        int amount = Math.min(16, chunks.size());

        for (int i = 0; i < amount; i++) {
            Chunk chunk = chunks.get(snowChunkCursor);

            World world = chunk.getWorld();

            // Две случайные попытки на каждый чанк.
            for (int attempt = 0; attempt < 2; attempt++) {
                int x = (chunk.getX() << 4)
                        + ThreadLocalRandom.current().nextInt(16);

                int z = (chunk.getZ() << 4)
                        + ThreadLocalRandom.current().nextInt(16);

                accumulateSnow(world, x, z);
            }

            snowChunkCursor++;

            if (snowChunkCursor >= chunks.size()) {
                snowChunkCursor = 0;
            }
        }
    }

    private void accumulateSnow(World world, int x, int z) {
        Block highest = world.getHighestBlockAt(x, z);

        // Если сверху уже лежит снег, увеличиваем его толщину.
        if (highest.getType() == Material.SNOW) {
            if (highest.getBlockData() instanceof Snow snow) {
                int layers = snow.getLayers();

                if (layers < 8) {
                    snow.setLayers(layers + 1);
                    highest.setBlockData(snow);
                }
            }

            return;
        }

        // Проверяем возможность разместить новый слой снега.
        if (!highest.getType().isSolid()) {
            return;
        }

        int snowY = highest.getY() + 1;

        if (snowY >= world.getMaxHeight()) {
            return;
        }

        Block above = world.getBlockAt(x, snowY, z);

        if (above.getType() == Material.AIR) {
            above.setType(Material.SNOW);
        }
    }

    // =====================================================
    // ЧАСТИЦЫ СНЕГОПАДА
    // =====================================================

    private void processSnowParticles() {
        List<Chunk> chunks = getLoadedNormalChunks();

        if (chunks.isEmpty()) {
            particleChunkCursor = 0;
            return;
        }

        if (particleChunkCursor >= chunks.size()) {
            particleChunkCursor = 0;
        }

        // За один запуск обрабатываем максимум 6 чанков.
        int amount = Math.min(6, chunks.size());

        for (int i = 0; i < amount; i++) {
            Chunk chunk = chunks.get(particleChunkCursor);
            World world = chunk.getWorld();

            for (int particle = 0; particle < 3; particle++) {
                int x = (chunk.getX() << 4)
                        + ThreadLocalRandom.current().nextInt(16);

                int z = (chunk.getZ() << 4)
                        + ThreadLocalRandom.current().nextInt(16);

                int highestY = world.getHighestBlockYAt(x, z);

                double y = highestY + ThreadLocalRandom.current()
                        .nextDouble(2, 8);

                y = Math.min(y, world.getMaxHeight() - 1);

                world.spawnParticle(
                        Particle.SNOWFLAKE,
                        x + 0.5,
                        y,
                        z + 0.5,
                        1,
                        0.35,
                        0.5,
                        0.35,
                        0.01
                );
            }

            particleChunkCursor++;

            if (particleChunkCursor >= chunks.size()) {
                particleChunkCursor = 0;
            }
        }
    }

    // =====================================================
    // СИСТЕМА ХОЛОДА
    // =====================================================

    private void checkPlayerTemperature(Player player) {
        if (player.getGameMode().name().equals("CREATIVE")
                || player.getGameMode().name().equals("SPECTATOR")) {
            return;
        }

        World world = player.getWorld();

        // Холод действует только в обычном мире.
        if (world.getEnvironment() != World.Environment.NORMAL) {
            return;
        }

        Location location = player.getLocation();

        // Проверяем, находится ли игрок под открытым небом.
        boolean outdoors =
                world.getHighestBlockYAt(location) <= location.getBlockY();

        // Под крышей холод не действует.
        if (!outdoors) {
            reduceFreeze(player, 40);
            return;
        }

        // Полный комплект кожаной брони защищает от холода.
        if (hasFullLeatherArmor(player)) {
            reduceFreeze(player, 40);

            player.sendActionBar(
                    Component.text("§aВы защищены кожаной бронёй от холода")
            );

            return;
        }

        // Источник тепла поблизости согревает игрока.
        if (isNearHeat(location)) {
            reduceFreeze(player, 40);

            player.sendActionBar(
                    Component.text("§6Вы согреваетесь возле источника тепла")
            );

            return;
        }

        // Тяжёлая броня ускоряет замерзание.
        if (hasHeavyArmor(player)) {
            player.setFreezeTicks(
                    Math.min(
                            player.getMaxFreezeTicks(),
                            player.getFreezeTicks() + 35
                    )
            );

            player.sendActionBar(
                    Component.text("§cТяжёлая броня ускоряет замерзание!")
            );

        } else {
            player.setFreezeTicks(
                    Math.min(
                            player.getMaxFreezeTicks(),
                            player.getFreezeTicks() + 20
                    )
            );

            player.sendActionBar(
                    Component.text("§bВам холодно! Найдите укрытие или тепло.")
            );
        }
    }

    // =====================================================
    // ПРОВЕРКА КОЖАНОЙ БРОНИ
    // =====================================================

    private boolean hasFullLeatherArmor(Player player) {
        ItemStack[] armor = player.getInventory().getArmorContents();

        if (armor.length < 4) {
            return false;
        }

        return armor[0] != null
                && armor[0].getType() == Material.LEATHER_BOOTS

                && armor[1] != null
                && armor[1].getType() == Material.LEATHER_LEGGINGS

                && armor[2] != null
                && armor[2].getType() == Material.LEATHER_CHESTPLATE

                && armor[3] != null
                && armor[3].getType() == Material.LEATHER_HELMET;
    }

    // =====================================================
    // ПРОВЕРКА ТЯЖЁЛОЙ БРОНИ
    // =====================================================

    private boolean hasHeavyArmor(Player player) {
        for (ItemStack item : player.getInventory().getArmorContents()) {
            if (item != null && HEAVY_ARMOR.contains(item.getType())) {
                return true;
            }
        }

        return false;
    }

    // =====================================================
    // ПРОВЕРКА ИСТОЧНИКОВ ТЕПЛА
    // =====================================================

    private boolean isNearHeat(Location location) {
        World world = location.getWorld();

        if (world == null) {
            return false;
        }

        int centerX = location.getBlockX();
        int centerY = location.getBlockY();
        int centerZ = location.getBlockZ();

        // Проверяем область радиусом 4 блока.
        for (int x = -4; x <= 4; x++) {
            for (int y = -4; y <= 4; y++) {
                for (int z = -4; z <= 4; z++) {

                    // Не проверяем углы за пределами радиуса.
                    if (x * x + y * y + z * z > 16) {
                        continue;
                    }

                    Material material = world.getBlockAt(
                            centerX + x,
                            centerY + y,
                            centerZ + z
                    ).getType();

                    if (HEAT_BLOCKS.contains(material)) {
                        return true;
                    }
                }
            }
        }

        return false;
    }

    // =====================================================
    // УМЕНЬШЕНИЕ ЗАМЕРЗАНИЯ
    // =====================================================

    private void reduceFreeze(Player player, int amount) {
        player.setFreezeTicks(
                Math.max(0, player.getFreezeTicks() - amount)
        );
    }

    // =====================================================
    // КОМАНДА /winter ON И /winter OFF
    // =====================================================

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!sender.hasPermission("winterevent.admin")) {
            sender.sendMessage("§cУ вас нет прав на эту команду!");
            return true;
        }

        if (args.length != 1) {
            sender.sendMessage("§eИспользование: /winter <on|off>");
            return true;
        }

        if (args[0].equalsIgnoreCase("on")) {
            enabled = true;

            getConfig().set("enabled", true);
            saveConfig();

            sender.sendMessage("§aЗимний эффект включён!");
            return true;
        }

        if (args[0].equalsIgnoreCase("off")) {
            enabled = false;

            getConfig().set("enabled", false);
            saveConfig();

            sender.sendMessage("§cЗимний эффект выключен!");
            return true;
        }

        sender.sendMessage("§eИспользование: /winter <on|off>");
        return true;
    }
}


