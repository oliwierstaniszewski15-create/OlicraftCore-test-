package pl.olicraft.core.dungeons;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import pl.olicraft.core.economy.EconomyStore;
import pl.olicraft.core.economy.ChequeListener;
import pl.olicraft.core.weapons.SpecialWeaponManager;

import java.util.*;

/** Runs a fixed three-stage dungeon: two mob chambers followed by the tier boss. */
public final class DungeonRunManager implements Listener {
    private final JavaPlugin plugin;
    private final DungeonStructureGenerator builder;
    private final DungeonBossManager bosses;
    private final EconomyStore economy;
    private final ChequeListener chequeItems;
    private final SpecialWeaponManager weapons;
    private static final UUID DUNGEON_BANK = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private final NamespacedKey runKey;
    private final Map<UUID, Run> active = new HashMap<>();
    private final Set<String> lockedChests = new HashSet<>();
    private final Random random = new Random();

    private static final class Run {
        final String tier; final Location origin; final Location[] rooms; final Location[] chests; final Location[] bossChests; final Location bossRoom; final String id=UUID.randomUUID().toString();
        final Set<UUID> mobs = new HashSet<>(); final Set<UUID> players = new HashSet<>();
        int stage = 1; UUID boss;
        Run(String tier, Location origin, Location[] rooms, Location[] chests, Location[] bossChests, Location bossRoom) {
            this.tier=tier; this.origin=origin.clone(); this.rooms=rooms; this.chests=chests; this.bossChests=bossChests; this.bossRoom=bossRoom;
        }
    }

    public DungeonRunManager(JavaPlugin plugin, DungeonStructureGenerator builder, DungeonBossManager bosses, EconomyStore economy, ChequeListener chequeItems, SpecialWeaponManager weapons) {
        this.plugin=plugin; this.builder=builder; this.bosses=bosses; this.economy=economy; this.chequeItems=chequeItems; this.weapons=weapons;
        this.runKey=new NamespacedKey(plugin,"dungeon_run_id");
    }

    public void start(Player player, String tier) {
        start(player, tier, player.getLocation().getBlock().getLocation());
    }

    public void start(Player player, String tier, Location requestedOrigin) {
        if (!List.of("F","E","B","A","S","S+").contains(tier)) throw new IllegalArgumentException("Nieznany poziom lochu.");
        if (!player.getWorld().getName().equalsIgnoreCase(plugin.getConfig().getString("dungeons.auto-spawn.world","world_nether")))
            throw new IllegalArgumentException("Lochy uruchamiaj w Netherze.");
        if(active.containsKey(player.getUniqueId())) throw new IllegalArgumentException("Masz już aktywny loch.");
        Location origin=requestedOrigin.getBlock().getLocation();
        DungeonStructureGenerator.BuildResult built=builder.build(origin,tier);
        Location[] rooms={origin.clone().add(25.5,1,2.5),origin.clone().add(45.5,1,2.5)};
        Location[] chests={built.roomChestOne(),built.roomChestTwo()};
        Run run=new Run(tier,origin,rooms,chests,new Location[]{built.chestOne(),built.chestTwo()},built.bossRoom().clone().add(0,2,0));
        run.players.add(player.getUniqueId());
        active.put(player.getUniqueId(),run);
        for(Location chest:chests) lockedChests.add(key(chest));
        lockedChests.add(key(built.chestOne()));
        lockedChests.add(key(built.chestTwo()));
        player.teleport(built.entrance());
        player.sendMessage(ChatColor.GOLD+"Loch "+tier+" rozpoczęty! Pokonaj wszystkie potwory w komnacie.");
        spawnWave(run);
    }

    private void spawnWave(Run run) {
        run.mobs.clear();
        Location center=run.rooms[run.stage-1];
        EntityType[] pool=switch(run.tier) {
            case "F" -> new EntityType[]{EntityType.ZOMBIE,EntityType.SKELETON};
            case "E" -> new EntityType[]{EntityType.STRAY,EntityType.HUSK};
            case "B" -> new EntityType[]{EntityType.CAVE_SPIDER,EntityType.PIGLIN};
            case "A" -> new EntityType[]{EntityType.VINDICATOR,EntityType.BLAZE};
            case "S" -> new EntityType[]{EntityType.HOGLIN,EntityType.PIGLIN_BRUTE};
            default -> new EntityType[]{EntityType.HOGLIN,EntityType.BLAZE,EntityType.PIGLIN_BRUTE};
        };
        int count=run.tier.equals("S+")?5:run.tier.equals("S")?4:3;
        for(int i=0;i<count;i++) {
            Location at=center.clone().add(random.nextDouble()*5-2.5,0,random.nextDouble()*3-1.5);
            Entity entity=center.getWorld().spawnEntity(at,pool[random.nextInt(pool.length)]);
            if(entity instanceof LivingEntity living) {
                living.getPersistentDataContainer().set(runKey,PersistentDataType.STRING,runId(run));
                if (living instanceof Mob mob) mob.setRemoveWhenFarAway(false);
                run.mobs.add(entity.getUniqueId());
            } else entity.remove();
        }
        if (run.mobs.isEmpty()) {
            playerMessage(run, ChatColor.RED + "Nie udało się utworzyć fali potworów. Loch został przerwany.");
            abortRun(run);
            return;
        }
        playerMessage(run,ChatColor.YELLOW+"Komnata "+run.stage+"/2: pokonaj "+run.mobs.size()+" przeciwników.");
    }
    private String runId(Run run){ return run.id; }

    @EventHandler public void onMobDeath(EntityDeathEvent event) {
        String id=event.getEntity().getPersistentDataContainer().get(runKey,PersistentDataType.STRING);
        if(id==null)return;
        Run run=active.values().stream().filter(r->runId(r).equals(id)).findFirst().orElse(null);
        if(run==null)return;
        if(event.getEntity().getUniqueId().equals(run.boss))return;
        run.mobs.remove(event.getEntity().getUniqueId());
        if(!run.mobs.isEmpty())return;
        unlockAndReward(run,run.stage-1);
        if(run.stage==1) { run.stage=2; spawnWave(run); }
        else spawnBoss(run);
    }

    private void spawnBoss(Run run) {
        LivingEntity boss=bosses.spawnBoss(run.bossRoom,run.tier);
        if(boss==null){playerMessage(run,ChatColor.RED+"Nie udało się przywołać bossa. Loch został przerwany.");abortRun(run);return;}
        boss.getPersistentDataContainer().set(runKey,PersistentDataType.STRING,runId(run));
        run.boss=boss.getUniqueId();
        playerMessage(run,ChatColor.RED+"BOSS "+run.tier+" pojawił się! Po jego pokonaniu odblokują się dwie skrzynie.");
    }

    @EventHandler public void onBossDeath(EntityDeathEvent event) {
        String id=event.getEntity().getPersistentDataContainer().get(runKey,PersistentDataType.STRING);
        if(id==null)return;
        Run run=active.values().stream().filter(r->runId(r).equals(id)).findFirst().orElse(null);
        if(run==null||!event.getEntity().getUniqueId().equals(run.boss))return;
        for(int i=0;i<run.bossChests.length;i++) { Location chest=run.bossChests[i]; lockedChests.remove(key(chest)); fillChest(chest,run.tier,true); }
        rollSpecialWeaponLoot(run);
        playerMessage(run,ChatColor.GREEN+"Boss pokonany! Dwie skrzynie bossa zostały odblokowane. Loch ukończony!");
        active.values().removeIf(r->r==run);

    }


    private void rollSpecialWeaponLoot(Run run) {
        if (!plugin.getConfig().getBoolean("dungeons.special-weapons.enabled", true)) return;
        String tier = run.tier;
        if (tier.equals("S")) {
            double chance = plugin.getConfig().getDouble("dungeons.special-weapons.S.chance-per-boss-chest", 0.01);
            for (Location chestLoc : run.bossChests) if (weapons.roll(chance)) addWeaponToChest(chestLoc);
        } else if (tier.equals("S+")) {
            double chance = plugin.getConfig().getDouble("dungeons.special-weapons.S+.chance-per-boss-room", 0.05);
            if (weapons.roll(chance)) addWeaponToChest(run.bossChests[random.nextInt(run.bossChests.length)]);
        }
    }

    private void addWeaponToChest(Location location) {
        if (!(location.getBlock().getState() instanceof Container container)) return;
        Map<Integer, ItemStack> overflow = container.getInventory().addItem(weapons.randomWeapon());
        overflow.values().forEach(item -> location.getWorld().dropItemNaturally(location, item));
        container.update();
    }

    private void unlockAndReward(Run run,int index) {
        Location chest=run.chests[index]; lockedChests.remove(key(chest)); fillChest(chest,run.tier,false);
        int gateX = index == 0 ? 37 : 52;
        for (int dy = 1; dy <= 3; dy++) for (int dz = -1; dz <= 1; dz++) {
            Location gate = run.origin.clone().add(gateX, dy, dz);
            if (gate.getBlock().getType() == Material.IRON_BARS) gate.getBlock().setType(Material.AIR, false);
        }
        playerMessage(run,ChatColor.GREEN+"Komnata oczyszczona! Skrzynia odblokowana, przejście otwarte.");
    }

    private void fillChest(Location location,String tier,boolean bossRoom) {
        Block block=location.getBlock();
        if(!(block.getState() instanceof Container container))return;
        Inventory inv=container.getInventory(); inv.clear();
        int level=List.of("F","E","B","A","S","S+").indexOf(tier);
        Material[][] pools={
            {Material.BREAD,Material.IRON_INGOT,Material.ARROW,Material.IRON_PICKAXE},
            {Material.COOKED_BEEF,Material.GOLD_INGOT,Material.ARROW,Material.IRON_CHESTPLATE},
            {Material.GOLDEN_APPLE,Material.DIAMOND,Material.IRON_SWORD,Material.DIAMOND_PICKAXE},
            {Material.GOLDEN_APPLE,Material.DIAMOND,Material.DIAMOND_CHESTPLATE,Material.DIAMOND_SWORD},
            {Material.ENCHANTED_GOLDEN_APPLE,Material.DIAMOND_BLOCK,Material.NETHERITE_INGOT,Material.NETHERITE_PICKAXE},
            {Material.ENCHANTED_GOLDEN_APPLE,Material.NETHERITE_INGOT,Material.NETHERITE_CHESTPLATE,Material.NETHERITE_SWORD}
        };
        Material[] pool=pools[Math.max(0,level)];
        int items=bossRoom?7:4;
        for(int i=0;i<items;i++) inv.addItem(new ItemStack(pool[random.nextInt(pool.length)],1+random.nextInt(2)));
        double coins=(level+1)*(bossRoom?500:100);
        try {
            economy.deposit(DUNGEON_BANK,"Olicraft Dungeon",coins);
            String chequeId=economy.createCheque(DUNGEON_BANK,"Olicraft Dungeon",coins);
            if(chequeId!=null) { for(ItemStack overflow:inv.addItem(chequeItems.create(chequeId,coins)).values()) location.getWorld().dropItemNaturally(location,overflow); }
        } catch(Exception ex) { plugin.getLogger().warning("Nie udało się utworzyć czeku z lochu: "+ex.getMessage()); }
        container.update();
    }
    private void abortRun(Run run) {
        active.values().removeIf(r -> r == run);
        for (Location chest : run.chests) lockedChests.remove(key(chest));
        for (Location chest : run.bossChests) lockedChests.remove(key(chest));
        for (UUID mobId : run.mobs) { Entity entity = Bukkit.getEntity(mobId); if (entity != null) entity.remove(); }
        if (run.boss != null) { Entity boss = Bukkit.getEntity(run.boss); if (boss != null) boss.remove(); }
    }

    public void stop() {
        Set<Run> runs = new HashSet<>(active.values());
        for (Run run : runs) abortRun(run);
        for (World world : Bukkit.getWorlds()) for (Entity entity : world.getEntities()) {
            if (entity.getPersistentDataContainer().has(runKey, PersistentDataType.STRING)) entity.remove();
        }
        lockedChests.clear();
    }

    @EventHandler public void onPlayerQuit(PlayerQuitEvent event) {
        Run run = active.get(event.getPlayer().getUniqueId());
        if (run != null) { playerMessage(run, ChatColor.RED + "Loch przerwany, ponieważ gracz opuścił serwer."); abortRun(run); }
    }

    private Set<UUID> nearbyPlayers(Location loc,double radius){Set<UUID> out=new HashSet<>();for(Player p:loc.getWorld().getPlayers())if(p.getLocation().distanceSquared(loc)<=radius*radius)out.add(p.getUniqueId());return out;}

    @EventHandler public void onChestOpen(PlayerInteractEvent event) {
        if(event.getAction()!=Action.RIGHT_CLICK_BLOCK||event.getClickedBlock()==null)return;
        if(lockedChests.contains(key(event.getClickedBlock().getLocation()))) {event.setCancelled(true);event.getPlayer().sendMessage(ChatColor.RED+"Najpierw pokonaj wszystkie potwory w tej komnacie!");}
    }
    private String key(Location l){return l.getWorld().getName()+":"+l.getBlockX()+":"+l.getBlockY()+":"+l.getBlockZ();}
    private void playerMessage(Run run,String message){for(UUID id:run.players){Player p=Bukkit.getPlayer(id);if(p!=null)p.sendMessage(message);}}
}
