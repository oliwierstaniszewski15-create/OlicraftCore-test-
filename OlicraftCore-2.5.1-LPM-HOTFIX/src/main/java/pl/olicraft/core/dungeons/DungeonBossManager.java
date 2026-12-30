package pl.olicraft.core.dungeons;

import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Configurable dungeon bosses. Dungeon instances can call spawnBoss when their boss room is opened. */
public final class DungeonBossManager implements Listener {
    public record BossSpec(String tier, EntityType type, String name, double health, double damage) { }

    private final JavaPlugin plugin;
    private final NamespacedKey bossKey;
    private final NamespacedKey tierKey;
    private final Map<String, BossSpec> specs = new LinkedHashMap<>();

    public DungeonBossManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.bossKey = new NamespacedKey(plugin, "dungeon_boss");
        this.tierKey = new NamespacedKey(plugin, "dungeon_tier");
        loadSpecs();
    }

    private void loadSpecs() {
        add("F", EntityType.HUSK, "Piaskowy Strażnik", 30.0, 3.0);
        add("E", EntityType.STRAY, "Lodowy Łowca", 45.0, 4.0);
        add("B", EntityType.CAVE_SPIDER, "Jadowita Królowa", 60.0, 5.0);
        add("A", EntityType.VINDICATOR, "Egzekutor", 85.0, 6.0);
        add("S", EntityType.HOGLIN, "Netherowy Niszczyciel", 110.0, 7.0);
        add("S+", EntityType.RAVAGER, "Ravager Władca Lochu", 140.0, 8.0);
    }

    private void add(String tier, EntityType type, String defaultName, double defaultHealth, double defaultDamage) {
        String path = "dungeons.bosses." + tier;
        String entityName = plugin.getConfig().getString(path + ".name", defaultName);
        double health = Math.max(1.0, plugin.getConfig().getDouble(path + ".health", defaultHealth));
        double damage = Math.max(0.0, plugin.getConfig().getDouble(path + ".damage", defaultDamage));
        specs.put(tier, new BossSpec(tier, type, entityName, health, damage));
    }

    public BossSpec getSpec(String tier) {
        return specs.get(tier.toUpperCase(Locale.ROOT));
    }

    public LivingEntity spawnBoss(Location location, String tier) {
        BossSpec spec = getSpec(tier);
        if (spec == null || location.getWorld() == null) return null;
        Entity spawned = location.getWorld().spawnEntity(location, spec.type());
        if (!(spawned instanceof LivingEntity boss)) {
            spawned.remove();
            return null;
        }
        boss.setCustomName(color("&c&lBOSS &8» &e" + spec.name() + " &7[" + spec.tier() + "]"));
        boss.setCustomNameVisible(true);
        if (boss instanceof Mob mob) mob.setRemoveWhenFarAway(false);
        var maxHealth = boss.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth != null) {
            maxHealth.setBaseValue(spec.health());
            boss.setHealth(spec.health());
        }
        boss.getPersistentDataContainer().set(bossKey, PersistentDataType.BYTE, (byte) 1);
        boss.getPersistentDataContainer().set(tierKey, PersistentDataType.STRING, spec.tier());
        return boss;
    }

    @EventHandler
    public void onBossDamage(EntityDamageByEntityEvent event) {
        Entity damager = event.getDamager();
        if (!damager.getPersistentDataContainer().has(bossKey, PersistentDataType.BYTE)) return;
        String tier = damager.getPersistentDataContainer().get(tierKey, PersistentDataType.STRING);
        BossSpec spec = tier == null ? null : specs.get(tier);
        if (spec != null) event.setDamage(spec.damage());
    }

    @EventHandler
    public void onBossDeath(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (!entity.getPersistentDataContainer().has(bossKey, PersistentDataType.BYTE)) return;
        String tier = entity.getPersistentDataContainer().get(tierKey, PersistentDataType.STRING);
        event.getDrops().clear();
        event.setDroppedExp(0);
        if (tier != null) plugin.getServer().broadcastMessage(color("&8[&bOlicraft&8] &aBoss lochu " + tier + " został pokonany!"));
    }

    private String color(String input) {
        return ChatColor.translateAlternateColorCodes('&', input);
    }
}
