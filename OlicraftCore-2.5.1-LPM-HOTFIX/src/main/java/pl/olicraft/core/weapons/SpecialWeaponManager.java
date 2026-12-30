package pl.olicraft.core.weapons;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** Active skills for Olicraft's four elemental weapons. */
public final class SpecialWeaponManager implements Listener {
    private final JavaPlugin plugin;
    private final NamespacedKey weaponKey;
    private final Map<UUID, Charge> charges = new HashMap<>();
    private final Map<String, Long> cooldowns = new HashMap<>();
    private final Set<UUID> trapped = new HashSet<>();

    private record Charge(String weapon, int ticks, BukkitTask task, int slot, BossBar bar) {}

    public SpecialWeaponManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.weaponKey = new NamespacedKey(plugin, "olicraft_weapon");
    }

    public ItemStack create(String id) {
        String key = id.toLowerCase(Locale.ROOT);
        Material material; String name; List<String> lore;
        switch (key) {
            case "inferno" -> { material = Material.BLAZE_ROD; name = "&c&lInferno"; lore = List.of("&7Broń żywiołu ognia", "&cPPM: Fireball – ładowanie 5 s", "&6LPM: Fire Laser – podpalenie VII"); }
            case "tidal" -> { material = Material.TRIDENT; name = "&b&lTidal"; lore = List.of("&7Broń żywiołu wody", "&bPPM: Water Wave – ładowanie 3 s", "&3LPM: Riptide – mobilność bez obrażeń"); }
            case "windmace" -> { material = Material.MACE; name = "&f&lWindmace"; lore = List.of("&7Broń żywiołu powietrza", "&fLPM: Mace – Wind Burst II, Density VII", "&bPPM: potężny wyrzut w górę"); }
            case "terra" -> { material = Material.NETHERITE_HOE; name = "&2&lTerra"; lore = List.of("&7Rękawice Ziemi", "&2LPM: Earth Trap – 1 serce/s przez 5 s", "&aPPM: Earth Dash – trzy kopce za graczem"); }
            default -> throw new IllegalArgumentException("Nieznana broń. Dostępne: inferno, tidal, windmace, terra.");
        }
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color(name));
        meta.setLore(lore.stream().map(this::color).toList());
        meta.getPersistentDataContainer().set(weaponKey, PersistentDataType.STRING, key);
        meta.setUnbreakable(true);
        if (key.equals("windmace")) {
            meta.addEnchant(Enchantment.WIND_BURST, 2, true);
            meta.addEnchant(Enchantment.DENSITY, 7, true);
        }
        item.setItemMeta(meta);
        return item;
    }

    public boolean isSpecial(ItemStack item) {
        return item != null && item.hasItemMeta() && item.getItemMeta().getPersistentDataContainer().has(weaponKey, PersistentDataType.STRING);
    }
    public ItemStack randomWeapon() {
        String[] ids = {"inferno", "tidal", "windmace", "terra"};
        return create(ids[ThreadLocalRandom.current().nextInt(ids.length)]);
    }
    public boolean roll(double chance) { return ThreadLocalRandom.current().nextDouble() < Math.max(0.0, Math.min(1.0, chance)); }

    @EventHandler(ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (event.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) return;
        ItemStack item = event.getItem();
        if (!isSpecial(item)) return;
        String id = weaponId(item);
        Action action = event.getAction();
        if (action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK) {
            if (!id.equals("windmace")) event.setCancelled(true);
            switch (id) {
                case "inferno" -> fireLaser(player);
                case "tidal" -> riptide(player);
                case "windmace" -> { /* normal mace hit is handled by vanilla */ }
                case "terra" -> earthTrap(player, findTarget(player, 8.0));
            }
        } else if (action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK) {
            event.setCancelled(true);
            switch (id) {
                case "inferno" -> beginCharge(player, id, plugin.getConfig().getInt("weapons.inferno.charge-seconds", 5) * 20);
                case "tidal" -> beginCharge(player, id, 60);
                case "windmace" -> windLaunch(player);
                case "terra" -> earthDash(player);
            }
        }
    }

    private void beginCharge(Player player, String id, int durationTicks) {
        if (charges.containsKey(player.getUniqueId())) return;
        long cooldown = plugin.getConfig().getLong(id.equals("inferno") ? "weapons.inferno.fireball-cooldown-seconds" : "weapons.tidal.wave-cooldown-seconds", id.equals("inferno") ? 8L : 5L) * 1_000L;
        if (!ready(player, id, cooldown)) return;

        String weaponName = id.equals("inferno") ? "Inferno" : "Tidal";
        int seconds = durationTicks / 20;
        final int slot = player.getInventory().getHeldItemSlot();
        final int[] elapsed = {0};
        BarColor barColor = id.equals("tidal") ? BarColor.BLUE : BarColor.RED;
        BossBar bar = Bukkit.createBossBar(
                color(id.equals("tidal") ? "&b&lTidal &8» &3Ładowanie Water Wave" : "&c&lInferno &8» &6Ładowanie Fireballa"),
                barColor, BarStyle.SOLID);
        bar.setProgress(0.0);
        bar.addPlayer(player);
        bar.setVisible(true);

        final BukkitTask[] taskRef = new BukkitTask[1];
        taskRef[0] = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!player.isOnline() || !player.isValid() || player.isDead()
                    || player.getInventory().getHeldItemSlot() != slot
                    || !id.equals(weaponId(player.getInventory().getItemInMainHand()))) {
                cancelCharge(player, true);
                return;
            }
            elapsed[0]++;
            double progress = Math.min(1.0, elapsed[0] / (double) durationTicks);
            bar.setProgress(progress);
            bar.setTitle(color((id.equals("inferno") ? "&c&lInferno" : "&b&lTidal")
                    + " &8» &6Ładowanie: &e" + String.format(Locale.US, "%.1f", progress * seconds) + "/" + seconds + " s"));
            if (elapsed[0] % 10 == 0) {
                Location effect = player.getLocation().add(0, 1.0, 0);
                if (id.equals("inferno")) {
                    player.getWorld().spawnParticle(Particle.FLAME, effect, 14, 0.35, 0.45, 0.35, 0.015);
                    player.getWorld().playSound(player.getLocation(), Sound.BLOCK_FIRE_AMBIENT, 0.25f, 1.2f + (elapsed[0] / 20) * 0.08f);
                } else {
                    player.getWorld().spawnParticle(Particle.BUBBLE, effect, 12, 0.35, 0.45, 0.35, 0.02);
                    player.getWorld().spawnParticle(Particle.SPLASH, effect, 5, 0.3, 0.3, 0.3, 0.02);
                    player.getWorld().playSound(player.getLocation(), Sound.BLOCK_BUBBLE_COLUMN_UPWARDS_AMBIENT, 0.25f, 1.4f);
                }
            }
            if (elapsed[0] >= durationTicks) {
                charges.remove(player.getUniqueId());
                taskRef[0].cancel();
                bar.removeAll();
                bar.setVisible(false);
                if (id.equals("inferno")) launchFireball(player); else waterWave(player);
                setCooldown(player, id, cooldown);
            }
        }, 1L, 1L);
        charges.put(player.getUniqueId(), new Charge(id, durationTicks, taskRef[0], slot, bar));
        player.sendMessage(color("&8[&bOlicraft&8] &eNie ruszaj się przez " + seconds + " sekund, aby naładować " + weaponName + "."));
    }

    private void cancelCharge(Player player, boolean notify) {
        Charge charge = charges.remove(player.getUniqueId());
        if (charge != null) {
            charge.task().cancel();
            charge.bar().removeAll();
            charge.bar().setVisible(false);
            if (notify && player.isOnline()) player.sendActionBar(color("&cŁadowanie przerwane!"));
        }
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) { cancelCharge(event.getPlayer(), false); }
    @EventHandler public void onHeld(PlayerItemHeldEvent event) { cancelCharge(event.getPlayer(), true); }
    @EventHandler public void onSwap(PlayerSwapHandItemsEvent event) { cancelCharge(event.getPlayer(), true); }

    // Obrót kamery jest dozwolony; zmiana pozycji (także skok/knockback) przerywa ładowanie.
    @EventHandler public void onMove(PlayerMoveEvent event) {
        if (!charges.containsKey(event.getPlayer().getUniqueId()) || event.getTo() == null) return;
        Location from = event.getFrom();
        Location to = event.getTo();
        if (from.getWorld() != to.getWorld()
                || from.getX() != to.getX()
                || from.getY() != to.getY()
                || from.getZ() != to.getZ()) {
            cancelCharge(event.getPlayer(), true);
        }
    }

    @EventHandler public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player p && charges.containsKey(p.getUniqueId())) cancelCharge(p, true);
    }

    public void shutdown() {
        for (Charge charge : charges.values()) {
            charge.task().cancel();
            charge.bar().removeAll();
            charge.bar().setVisible(false);
        }
        charges.clear();
    }

    private String cooldownKey(Player player, String ability) {
        return player.getUniqueId() + ":" + ability;
    }

    private boolean ready(Player player, String ability, long cooldown) {
        long until = cooldowns.getOrDefault(cooldownKey(player, ability), 0L);
        if (until > System.currentTimeMillis()) {
            player.sendActionBar(color("&cOdnowienie: " + ((until - System.currentTimeMillis() + 999) / 1000) + " s"));
            return false;
        }
        return true;
    }

    private void setCooldown(Player player, String ability, long cooldown) {
        cooldowns.put(cooldownKey(player, ability), System.currentTimeMillis() + cooldown);
    }

    private void fireLaser(Player player) {
        long laserCooldown = plugin.getConfig().getLong("weapons.inferno.laser-cooldown-millis", 1500L);
        if (!ready(player, "inferno-laser", laserCooldown)) return;
        setCooldown(player, "inferno-laser", laserCooldown);
        Vector direction = player.getEyeLocation().getDirection().normalize();
        Location start = player.getEyeLocation().clone();
        double range = plugin.getConfig().getDouble("weapons.inferno.laser-range", 12.0);
        for (double d = 0.5; d <= range; d += 0.35) {
            Location point = start.clone().add(direction.clone().multiply(d));
            player.getWorld().spawnParticle(Particle.FLAME, point, 5, 0.08, 0.08, 0.08, 0.01);
            player.getWorld().spawnParticle(Particle.SMALL_FLAME, point, 2, 0.05, 0.05, 0.05, 0.01);
            if (!point.getBlock().isPassable()) break;
            for (Entity entity : player.getWorld().getNearbyEntities(point, 0.45, 0.45, 0.45)) {
                if (entity instanceof LivingEntity target && target != player) {
                    int fireTicks = plugin.getConfig().getInt("weapons.inferno.laser-fire-seconds", 28) * 20;
                    target.setFireTicks(Math.max(target.getFireTicks(), fireTicks)); // efekt Fire Aspect VII
                    player.getWorld().playSound(point, Sound.ITEM_FIRECHARGE_USE, 0.6f, 1.5f);
                    return;
                }
            }
        }
        player.getWorld().playSound(start, Sound.ITEM_FIRECHARGE_USE, 0.5f, 1.7f);
    }

    private void launchFireball(Player player) {
        SmallFireball fireball = player.launchProjectile(SmallFireball.class);
        fireball.setIsIncendiary(true);
        fireball.setYield(0);
        double speed = plugin.getConfig().getDouble("weapons.inferno.fireball-speed", 1.8);
        fireball.setVelocity(player.getEyeLocation().getDirection().normalize().multiply(speed));
        fireball.setMetadata("olicraft_inferno", new org.bukkit.metadata.FixedMetadataValue(plugin, true));
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 1f, 0.7f);
        player.sendMessage(color("&cInferno: &6Fireball wystrzelony!"));
    }

    @EventHandler(ignoreCancelled = true)
    public void onFireballDamage(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof SmallFireball fireball && fireball.hasMetadata("olicraft_inferno")) {
            event.setDamage(plugin.getConfig().getDouble("weapons.inferno.fireball-damage", 12.0)); // normal armor mitigation applies
        }
    }

    private void waterWave(Player player) {
        Vector direction = player.getLocation().getDirection().setY(0).normalize();
        if (direction.lengthSquared() < 0.01) direction = new Vector(0, 0, 1);
        final Vector dir = direction;
        final World world = player.getWorld();
        final Location origin = player.getLocation().clone().add(0, 0.8, 0);
        final Set<UUID> hit = new HashSet<>();
        final double[] distance = {0};
        final int[] pulse = {0};
        final double range = plugin.getConfig().getDouble("weapons.tidal.wave-range", 10.0);
        final double damage = plugin.getConfig().getDouble("weapons.tidal.wave-damage", 6.0);
        final double knockback = plugin.getConfig().getDouble("weapons.tidal.wave-knockback", 1.5);
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (!player.isOnline() || !player.isValid() || player.isDead() || player.getWorld() != world) {
                task.cancel(); return;
            }
            distance[0] += 0.8;
            if (distance[0] > range) { task.cancel(); return; }
            Location center = origin.clone().add(dir.clone().multiply(distance[0]));
            if (!center.getBlock().isPassable()) { task.cancel(); return; }
            world.spawnParticle(Particle.SPLASH, center, 42, 1.0, 0.45, 1.0, 0.15);
            world.spawnParticle(Particle.BUBBLE, center, 22, 0.8, 0.4, 0.8, 0.08);
            world.spawnParticle(Particle.CLOUD, center, 8, 0.7, 0.25, 0.7, 0.025);
            if (pulse[0]++ % 3 == 0) world.playSound(center, Sound.ENTITY_PLAYER_SPLASH, 0.55f, 1.2f);
            for (Entity entity : world.getNearbyEntities(center, 1.5, 1.2, 1.5)) {
                if (entity instanceof LivingEntity target && target != player && hit.add(target.getUniqueId())) {
                    target.damage(damage, player); // zwykłe obrażenia: pancerz nadal je redukuje
                    Vector push = dir.clone().multiply(knockback).setY(0.55);
                    target.setVelocity(push);
                }
            }
        }, 0L, 2L);
        player.sendMessage(color("&bTidal: &3Water Wave wystrzelona!"));
        world.playSound(player.getLocation(), Sound.ITEM_TRIDENT_THROW, 0.9f, 0.8f);
    }

    private void riptide(Player player) {
        long cooldown = plugin.getConfig().getLong("weapons.tidal.riptide-cooldown-millis", 1_200L);
        if (!ready(player, "tidal-riptide", cooldown)) return;
        setCooldown(player, "tidal-riptide", cooldown);
        double speed = plugin.getConfig().getDouble("weapons.tidal.riptide-speed", 2.0);
        Vector velocity = player.getEyeLocation().getDirection().normalize().multiply(speed);
        player.setVelocity(velocity);
        Location effect = player.getLocation().clone().add(0, 1, 0);
        player.getWorld().spawnParticle(Particle.SPLASH, effect, 34, 0.7, 0.6, 0.7, 0.2);
        player.getWorld().spawnParticle(Particle.BUBBLE, effect, 18, 0.5, 0.4, 0.5, 0.1);
        player.getWorld().playSound(player.getLocation(), Sound.ITEM_TRIDENT_RIPTIDE_3, 1f, 1.1f);
        player.sendActionBar(color("&bTidal: &3Riptide!"));
    }

    // Atakowanie encji nie wywołuje PlayerInteractEvent. Obsługujemy więc LPM
    // również przez animację ręki; cooldowny zapobiegają podwójnemu aktywowaniu
    // umiejętności, gdy serwer wyśle oba zdarzenia.
    @EventHandler(ignoreCancelled = true)
    public void onSpecialWeaponSwing(PlayerAnimationEvent event) {
        if (event.getAnimationType() != PlayerAnimationType.ARM_SWING) return;
        Player player = event.getPlayer();
        switch (weaponId(player.getInventory().getItemInMainHand())) {
            case "inferno" -> fireLaser(player);
            case "tidal" -> riptide(player);
            case "terra" -> earthTrap(player, findTarget(player, 8.0));
            // Windmace zachowuje standardowy atak maczugą.
        }
    }

    private void windLaunch(Player player) {
        long cooldown = plugin.getConfig().getLong("weapons.windmace.launch-cooldown-millis", 2500L);
        if (!ready(player, "windmace-launch", cooldown)) return;
        setCooldown(player, "windmace-launch", cooldown);

        // Wind Charge-like burst: a strong vertical impulse, with a small forward push
        // so the player follows the direction they are looking without losing lift.
        Vector look = player.getEyeLocation().getDirection().normalize();
        Vector horizontal = look.clone().setY(0);
        if (horizontal.lengthSquared() > 0.0001) horizontal.normalize().multiply(
                plugin.getConfig().getDouble("weapons.windmace.forward-power", 0.45));
        double lift = plugin.getConfig().getDouble("weapons.windmace.vertical-power", 2.65);
        Vector velocity = horizontal.setY(lift);
        player.setVelocity(velocity);

        Location origin = player.getLocation().clone().add(0, 0.25, 0);
        World world = player.getWorld();
        world.spawnParticle(Particle.GUST, origin.clone().add(0, 0.8, 0), 2, 0.25, 0.25, 0.25, 0.02);
        world.spawnParticle(Particle.CLOUD, origin, 36, 0.65, 0.18, 0.65, 0.12);
        world.spawnParticle(Particle.SWEEP_ATTACK, origin, 8, 0.45, 0.15, 0.45, 0.01);
        world.playSound(player.getLocation(), Sound.ENTITY_BREEZE_WIND_BURST, 1f, 0.75f);
        player.sendActionBar(color("&fWindmace: &bWind Launch!"));
    }

    private void earthTrap(Player player, LivingEntity target) {
        if (target == null) { player.sendActionBar(color("&7Nie ma celu w zasięgu.")); return; }
        long cooldown = plugin.getConfig().getLong("weapons.terra.trap-cooldown-millis", 2_000L);
        if (!ready(player, "terra-trap", cooldown)) return;
        setCooldown(player, "terra-trap", cooldown);
        createTrap(player, target);
    }

    private void createTrap(Player owner, LivingEntity target) {
        UUID id = target.getUniqueId();
        if (trapped.contains(id)) return;
        trapped.add(id);
        Location center = target.getLocation().clone();
        World world = target.getWorld();
        for (int y = 0; y < 4; y++) {
            world.spawnParticle(Particle.BLOCK, center.clone().add(0, y * 0.32, 0), 32, 0.58, 0.16, 0.58, 0.1, Material.DEEPSLATE.createBlockData());
        }
        world.playSound(center, Sound.BLOCK_STONE_BREAK, 1f, 0.6f);
        int durationTicks = Math.max(20, plugin.getConfig().getInt("weapons.terra.trap-duration-seconds", 5) * 20);
        double damagePerSecond = Math.max(0.0, plugin.getConfig().getDouble("weapons.terra.trap-damage-per-second", 2.0));
        final int[] ticks = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (!target.isValid() || target.isDead() || ticks[0] >= durationTicks) {
                task.cancel(); trapped.remove(id); return;
            }
            ticks[0]++;
            target.setVelocity(new Vector(0, 0, 0));
            target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 5, 10, true, false, false));
            if (ticks[0] % 20 == 0) {
                if (damagePerSecond > 0) target.damage(damagePerSecond, DamageSource.builder(DamageType.MAGIC).build()); // MAGIC bypasses ordinary armor
                world.spawnParticle(Particle.BLOCK, target.getLocation(), 22, 0.45, 0.35, 0.45, 0.1, Material.DEEPSLATE.createBlockData());
            }
        }, 0L, 1L);
    }

    private void earthDash(Player player) {
        long cooldown = plugin.getConfig().getLong("weapons.terra.dash-cooldown-millis", 4_000L);
        if (!ready(player, "terra-dash", cooldown)) return;
        setCooldown(player, "terra-dash", cooldown);
        Vector direction = player.getLocation().getDirection().setY(0).normalize();
        if (direction.lengthSquared() < 0.01) direction = new Vector(0, 0, 1);
        Vector behind = direction.clone().multiply(-1);
        Location start = player.getLocation().clone();
        double dashSpeed = plugin.getConfig().getDouble("weapons.terra.dash-speed", 1.5);
        double dashLift = plugin.getConfig().getDouble("weapons.terra.dash-lift", 0.35);
        double spacing = plugin.getConfig().getDouble("weapons.terra.mound-spacing", 1.7);
        player.setVelocity(direction.clone().multiply(dashSpeed).setY(dashLift));
        player.getWorld().playSound(start, Sound.ENTITY_IRON_GOLEM_STEP, 1f, 0.7f);
        // Exactly three earth mounds are raised behind the dash path.
        for (int i = 1; i <= 3; i++) {
            Location mound = start.clone().add(behind.clone().multiply(i * spacing));
            mound.setY(start.getY());
            player.getWorld().spawnParticle(Particle.BLOCK, mound, 52, 0.65, 0.48, 0.65, 0.12, Material.DEEPSLATE_BRICKS.createBlockData());
            player.getWorld().spawnParticle(Particle.CLOUD, mound, 14, 0.45, 0.2, 0.45, 0.05);
            for (Entity entity : player.getWorld().getNearbyEntities(mound, 1.1, 1.2, 1.1)) {
                if (entity instanceof LivingEntity target && target != player) createTrap(player, target);
            }
        }
    }

    private LivingEntity findTarget(Player player, double range) {
        Vector direction = player.getEyeLocation().getDirection().normalize();
        RayTraceResult hit = player.getWorld().rayTraceEntities(player.getEyeLocation(), direction, range, 0.8,
                entity -> entity instanceof LivingEntity && entity != player);
        return hit != null && hit.getHitEntity() instanceof LivingEntity living ? living : null;
    }

    @EventHandler(ignoreCancelled = true)
    public void onOrdinaryHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player)) return;
        ItemStack held = player.getInventory().getItemInMainHand();
        if (!isSpecial(held)) return;
        if (!"windmace".equals(weaponId(held))) event.setCancelled(true);
    }

    private String weaponId(ItemStack item) {
        if (!isSpecial(item)) return "";
        return item.getItemMeta().getPersistentDataContainer().get(weaponKey, PersistentDataType.STRING);
    }
    private String color(String text) { return ChatColor.translateAlternateColorCodes('&', text); }
}
