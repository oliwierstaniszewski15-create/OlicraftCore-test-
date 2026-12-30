package pl.olicraft.core;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import pl.olicraft.core.economy.EconomyStore;
import pl.olicraft.core.economy.ChequeListener;
import pl.olicraft.core.economy.AuctionStore;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import pl.olicraft.core.dungeons.DungeonPortalManager;
import pl.olicraft.core.homes.HomeStore;
import pl.olicraft.core.teleport.TeleportManager;
import pl.olicraft.core.weapons.SpecialWeaponManager;

import java.io.File;
import java.util.*;

public final class OlicraftCore extends JavaPlugin implements CommandExecutor, TabCompleter {
    private EconomyStore economy;
    private AuctionStore auction;
    private ChequeListener chequeItems;
    private HomeStore homes;
    private TeleportManager teleports;
    private DungeonPortalManager dungeonPortals;
    private SpecialWeaponManager specialWeapons;
    private pl.olicraft.core.dungeons.DungeonBossManager dungeonBosses;
    private pl.olicraft.core.dungeons.DungeonStructureGenerator dungeonBuilder;
    private pl.olicraft.core.dungeons.DungeonRunManager dungeonRuns;
    private final Map<UUID, UUID> requests = new HashMap<>();

    @Override public void onEnable() {
        saveDefaultConfig();
        try {
            File db = new File(getDataFolder(), "olicraft.db");
            if (!getDataFolder().exists() && !getDataFolder().mkdirs()) throw new IllegalStateException("Nie mozna utworzyc folderu pluginu");
            economy = new EconomyStore(db);
            auction = new AuctionStore(db);
            chequeItems = new ChequeListener(this, economy);
            Bukkit.getPluginManager().registerEvents(chequeItems, this);
            homes = new HomeStore(db);
            teleports = new TeleportManager(this);
            specialWeapons = new SpecialWeaponManager(this);
            Bukkit.getPluginManager().registerEvents(specialWeapons, this);
            dungeonPortals = new DungeonPortalManager(this);
            dungeonBosses = new pl.olicraft.core.dungeons.DungeonBossManager(this);
            dungeonBuilder = new pl.olicraft.core.dungeons.DungeonStructureGenerator(this);
            Bukkit.getPluginManager().registerEvents(dungeonBosses, this);
            Bukkit.getPluginManager().registerEvents(dungeonPortals, this);
            dungeonRuns = new pl.olicraft.core.dungeons.DungeonRunManager(this, dungeonBuilder, dungeonBosses, economy, chequeItems, specialWeapons);
            Bukkit.getPluginManager().registerEvents(dungeonRuns, this);
            dungeonPortals.setPortalHandler((player,tier,entrance) -> { try { dungeonRuns.start(player,tier,entrance); return true; } catch (Exception ex) { player.sendMessage(ChatColor.RED + ex.getMessage()); return false; } });
            dungeonPortals.start();
        } catch (Exception ex) { getLogger().severe("Nie mozna uruchomic bazy danych: " + ex.getMessage()); Bukkit.getPluginManager().disablePlugin(this); return; }
        for (String name : List.of("bal","pay","baltop","top","shop","ah","sethome","home","homes","delhome","tpa","tpaccept","tpdeny","tpcancel","spawn","setspawn","rtp","oc","dungeon","weapon")) {
            PluginCommand c = getCommand(name); if (c != null) { c.setExecutor(this); c.setTabCompleter(this); }
        }
        getLogger().info("OlicraftCore 2.5.0 uruchomiony. Moduly: OliCoin, sklep, aukcje, czeki, homes, teleport, lochy i aktywne bronie żywiołów.");
    }
    @Override public void onDisable() { if (specialWeapons != null) specialWeapons.shutdown(); if (dungeonPortals != null) dungeonPortals.stop(); if (dungeonRuns != null) dungeonRuns.stop(); if (auction != null) auction.close(); if (economy != null) economy.close(); if (homes != null) homes.close(); }
    private String c(String s) { return ChatColor.translateAlternateColorCodes('&', "&8[&bOlicraft&8] &r" + s); }
    private void msg(CommandSender s, String m) { s.sendMessage(c(m)); }
    private boolean player(CommandSender s) { if (s instanceof Player) return true; msg(s,"Ta komenda jest tylko dla gracza."); return false; }
    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] a) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        try {
            switch (cmd) {
                case "bal" -> { if (!player(sender)) return true; Player p=(Player)sender; msg(p,"Saldo: &e"+economy.balance(p.getUniqueId())+" OC"); }
                case "pay" -> { if (!player(sender)) return true; if(a.length!=2){msg(sender,"Uzycie: /pay <gracz> <kwota>");return true;} Player p=(Player)sender, t=Bukkit.getPlayerExact(a[0]); if(t==null){msg(p,"Gracz musi byc online.");return true;} if(t.equals(p)){msg(p,"Nie możesz wysłać pieniędzy samemu sobie.");return true;} double n=parseAmount(a[1]); if(n<=0){msg(p,"Nieprawidlowa kwota.");return true;} if(economy.transfer(p.getUniqueId(),p.getName(),t.getUniqueId(),t.getName(),n)){msg(p,"Wyslano &e"+n+" OC &ado "+t.getName());msg(t,"Otrzymano &e"+n+" OC &aod "+p.getName());}else msg(p,"Brak srodkow."); }
                case "baltop", "top" -> { var top=economy.top(10); msg(sender,"&6TOP OliCoin:"); int i=1; for(var e:top) msg(sender,"&e"+(i++)+". &f"+e.name()+" &7- &a"+String.format(Locale.US,"%.2f",e.balance())+" OC"); }
                case "shop" -> handleShop(sender,a);
                case "weapon" -> {
                    if (!sender.hasPermission("olicraft.admin")) { msg(sender,"Brak uprawnień."); return true; }
                    if (a.length != 3 || !a[0].equalsIgnoreCase("give")) { msg(sender,"Użycie: /weapon give <gracz> <inferno|tidal|windmace|terra>"); return true; }
                    Player target = Bukkit.getPlayerExact(a[1]); if (target == null) { msg(sender,"Gracz musi być online."); return true; }
                    try { ItemStack weapon = specialWeapons.create(a[2]); Map<Integer,ItemStack> overflow = target.getInventory().addItem(weapon); overflow.values().forEach(item -> target.getWorld().dropItemNaturally(target.getLocation(),item)); msg(sender,"Przekazano broń " + a[2] + " graczowi " + target.getName() + "."); } catch (IllegalArgumentException ex) { msg(sender,ex.getMessage()); }
                }
                case "ah" -> handleAuction(sender,a);
                case "sethome" -> { if(!player(sender))return true; Player p=(Player)sender; String n=a.length>0?a[0]:"home"; int max=getConfig().getInt("settings.max-homes",3); if(!homes.hasHome(p.getUniqueId(),n)&&homes.count(p.getUniqueId())>=max){msg(p,"Osiagnieto limit domow: "+max);return true;} homes.set(p.getUniqueId(),n,p.getLocation()); msg(p,"Ustawiono dom &e"+n); }
                case "home" -> { if(!player(sender))return true; Player p=(Player)sender; String n=a.length>0?a[0]:"home"; var loc=homes.get(p.getUniqueId(),n); if(loc==null)msg(p,"Nie masz domu o nazwie "+n); else teleports.safeTeleport(p,loc,"Teleportowano do domu "+n); }
                case "homes" -> { if(!player(sender))return true; msg(sender,"Twoje domy: &e"+String.join(", ",homes.names(((Player)sender).getUniqueId()))); }
                case "delhome" -> { if(!player(sender))return true; if(a.length==0){msg(sender,"Uzycie: /delhome <nazwa>");return true;} msg(sender,homes.delete(((Player)sender).getUniqueId(),a[0])?"Usunieto dom.":"Nie znaleziono domu."); }
                case "tpa" -> { if(!player(sender))return true; if(a.length!=1){msg(sender,"Uzycie: /tpa <gracz>");return true;} Player p=(Player)sender,t=Bukkit.getPlayerExact(a[0]); if(t==null||t.equals(p)){msg(p,"Nie znaleziono gracza.");return true;} requests.put(t.getUniqueId(),p.getUniqueId()); msg(p,"Wyslano prosbe do "+t.getName()); msg(t,"Gracz "+p.getName()+" prosi o teleport. /tpaccept lub /tpdeny"); Bukkit.getScheduler().runTaskLater(this,()->requests.remove(t.getUniqueId(),p.getUniqueId()),getConfig().getLong("settings.tpa-expiry-seconds",60)*20L); }
                case "tpaccept" -> { if(!player(sender))return true; Player t=(Player)sender; UUID id=requests.remove(t.getUniqueId()); Player p=id==null?null:Bukkit.getPlayer(id); if(p==null)msg(t,"Brak aktywnej prosby."); else teleports.safeTeleport(p,t.getLocation(),"Zaakceptowano TPA do "+t.getName()); }
                case "tpdeny" -> { if(!player(sender))return true; UUID id=requests.remove(sender instanceof Player p?p.getUniqueId():new UUID(0,0)); msg(sender,id==null?"Brak aktywnej prosby.":"Odrzucono prosbe TPA."); }
                case "tpcancel" -> { if(!player(sender))return true; Player p=(Player)sender; requests.values().removeIf(v->v.equals(p.getUniqueId())); msg(p,"Anulowano twoje prosby TPA."); }
                case "setspawn" -> { if(!sender.hasPermission("olicraft.admin")){msg(sender,"Brak uprawnien.");return true;} if(!player(sender))return true; getConfig().set("spawn.world",((Player)sender).getWorld().getName()); getConfig().set("spawn.x",((Player)sender).getLocation().getX());getConfig().set("spawn.y",((Player)sender).getLocation().getY());getConfig().set("spawn.z",((Player)sender).getLocation().getZ());getConfig().set("spawn.yaw",((Player)sender).getLocation().getYaw());getConfig().set("spawn.pitch",((Player)sender).getLocation().getPitch());saveConfig();msg(sender,"Ustawiono spawn."); }
                case "spawn" -> { if(!player(sender))return true; var w=Bukkit.getWorld(getConfig().getString("spawn.world","world")); if(w==null){msg(sender,"Spawn nie jest ustawiony.");return true;} var l=new org.bukkit.Location(w,getConfig().getDouble("spawn.x"),getConfig().getDouble("spawn.y"),getConfig().getDouble("spawn.z"),(float)getConfig().getDouble("spawn.yaw"),(float)getConfig().getDouble("spawn.pitch")); teleports.safeTeleport((Player)sender,l,"Teleportowano na spawn."); }
                case "rtp" -> { if(!player(sender))return true; String dim=a.length==0?"overworld":a[0].toLowerCase(Locale.ROOT); if(!List.of("overworld","nether","end").contains(dim)){msg(sender,"Uzycie: /rtp [overworld|nether|end]");return true;} teleports.randomTeleport((Player)sender,dim); }
                case "oc" -> {
                    if (a.length == 2 && a[0].equalsIgnoreCase("cheque")) {
                        if (!player(sender)) return true;
                        Player p=(Player)sender; double amount=parseAmount(a[1]);
                        if (amount<=0) { msg(p,"Użycie: /oc cheque <kwota>"); return true; }
                        String chequeId=economy.createCheque(p.getUniqueId(),p.getName(),amount);
                        if (chequeId==null) { msg(p,"Nieprawidłowa kwota lub brak środków."); return true; }
                        giveOrDrop(p,chequeItems.create(chequeId,amount));
                        msg(p,"Utworzono czek na &e"+String.format(Locale.US,"%.2f",amount)+" OC.");
                    } else if (a.length==2 && a[0].equalsIgnoreCase("coin")) {
                        if(!player(sender))return true; Player p=(Player)sender; double amount=parseAmount(a[1]);
                        if(amount<=0){msg(p,"Użycie: /oc coin <kwota>");return true;}
                        String token=economy.createCheque(p.getUniqueId(),p.getName(),amount);
                        if(token==null){msg(p,"Nieprawidłowa kwota lub brak środków.");return true;}
                        giveOrDrop(p,chequeItems.createCoin(token,amount)); msg(p,"Wypłacono fizyczną monetę o wartości &e"+String.format(Locale.US,"%.2f",amount)+" OC.");
                    } else msg(sender,"OliCoin: /bal, /pay, /baltop, /oc cheque <kwota>, /oc coin <kwota>.");
                }
                case "dungeon" -> {
                    if (a.length > 0 && a[0].equalsIgnoreCase("run")) {
                        if (!(sender instanceof Player p)) { msg(sender,"Ta komenda jest tylko dla gracza."); return true; }
                        if (a.length < 2) { msg(p,"Użycie: /dungeon run <F|E|B|A|S|S+>"); return true; }
                        dungeonRuns.start(p,a[1].toUpperCase(Locale.ROOT));
                    } else if (a.length > 0 && a[0].equalsIgnoreCase("build")) {
                        if (!sender.hasPermission("olicraft.admin") || !(sender instanceof Player p)) { msg(sender, "Brak uprawnień lub komenda tylko dla gracza."); return true; }
                        if (a.length < 2) { msg(sender, "Użycie: /dungeon build <F|E|B|A|S|S+>"); return true; }
                        String tier = a[1].toUpperCase(Locale.ROOT);
                        if (!List.of("F", "E", "B", "A", "S", "S+").contains(tier)) { msg(sender, "Nieznany poziom lochu."); return true; }
                        if (!p.getWorld().getName().equalsIgnoreCase(getConfig().getString("dungeons.auto-spawn.world", "world_nether"))) { msg(p, "Lochy buduj w Netherze."); return true; }
                        var result = dungeonBuilder.build(p.getLocation().getBlock().getLocation(), tier);
                        msg(p, "Zbudowano epicki loch " + tier + "! Wejście: " + result.entrance().getBlockX() + " " + result.entrance().getBlockY() + " " + result.entrance().getBlockZ() + ". Sala bossa: " + result.bossRoom().getBlockX() + " " + result.bossRoom().getBlockY() + " " + result.bossRoom().getBlockZ());
                    } else if (a.length > 0 && a[0].equalsIgnoreCase("testboss")) {
                        if (!sender.hasPermission("olicraft.admin") || !(sender instanceof Player p)) { msg(sender, "Brak uprawnień lub komenda tylko dla gracza."); return true; }
                        if (a.length < 2) { msg(sender, "Użycie: /dungeon testboss <F|E|B|A|S|S+>"); return true; }
                        var loc = p.getLocation().add(p.getLocation().getDirection().normalize().multiply(4));
                        var boss = dungeonBosses.spawnBoss(loc, a[1]);
                        if (boss == null) msg(p, "Nieznany poziom bossa. Użyj F, E, B, A, S lub S+.");
                        else msg(p, "Przywołano bossa lochu " + a[1].toUpperCase(Locale.ROOT) + ".");
                    } else if (a.length > 0 && (a[0].equalsIgnoreCase("coordinats") || a[0].equalsIgnoreCase("coordinates"))) {
                        List<String> active = dungeonPortals == null ? List.of() : dungeonPortals.describeActivePortals();
                        msg(sender, "&dAktywne wejscia do lochow:");
                        if (active.isEmpty()) msg(sender, "&7Obecnie nie ma aktywnych portali.");
                        else for (String line : active) msg(sender, line);
                    } else {
                        msg(sender, "Poziomy lochow: &eF, E, B, A, S, S+&7. Uzyj /dungeon coordinats.");
                    }
                }
            }
        } catch(Exception ex){ getLogger().severe("Blad /"+cmd+": "+ex.getMessage()); msg(sender,"Wystapil blad. Sprawdz konsole."); }
        return true;
    }
    private void giveOrDrop(Player p, ItemStack item) {
        Map<Integer,ItemStack> overflow=p.getInventory().addItem(item);
        overflow.values().forEach(left->p.getWorld().dropItemNaturally(p.getLocation(),left));
    }
    private void handleShop(CommandSender sender,String[] a) throws Exception {
        if(!player(sender))return; Player p=(Player)sender;
        if(a.length==0 || a[0].equalsIgnoreCase("list")) {
            msg(p,"&6Sklep OliCoin – ceny za 1 sztukę:");
            var section=getConfig().getConfigurationSection("shop.items");
            if(section==null){msg(p,"Brak skonfigurowanych przedmiotów w config.yml.");return;}
            for(String key:section.getKeys(false)) msg(p,"&e"+key+" &7kupno: &a"+section.getDouble(key+".buy")+" OC &7| sprzedaż: &c"+section.getDouble(key+".sell")+" OC");
            msg(p,"Użycie: /shop buy <MATERIAL> [ilość] lub /shop sell <MATERIAL> [ilość]."); return;
        }
        if(a.length<2){msg(p,"Użycie: /shop <buy|sell> <MATERIAL> [ilość]");return;}
        Material mat=Material.matchMaterial(a[1].toUpperCase(Locale.ROOT)); if(mat==null||!mat.isItem()){msg(p,"Nieznany przedmiot.");return;}
        int amount=1; if(a.length>2)try{amount=Integer.parseInt(a[2]);}catch(NumberFormatException ignored){}
        if(amount<1||amount>64*36){msg(p,"Ilość musi wynosić 1–2304.");return;}
        String path="shop.items."+mat.name(); if(!getConfig().contains(path)){msg(p,"Tego przedmiotu nie ma w sklepie.");return;}
        if(a[0].equalsIgnoreCase("buy")) {
            double unit=getConfig().getDouble(path+".buy",-1), total=unit*amount;
            if(unit<=0||!Double.isFinite(total)||total<=0){msg(p,"Ten przedmiot nie jest dostępny do kupienia.");return;}
            ItemStack stack=new ItemStack(mat,amount);
            if(!economy.withdraw(p.getUniqueId(),p.getName(),total)){msg(p,"Brak środków. Cena: &e"+String.format(Locale.US,"%.2f",total)+" OC");return;}
            giveOrDrop(p,stack); msg(p,"Kupiono "+amount+"x "+mat.name()+" za &e"+String.format(Locale.US,"%.2f",total)+" OC.");
        } else if(a[0].equalsIgnoreCase("sell")) {
            double unit=getConfig().getDouble(path+".sell",-1), total=unit*amount;
            if(unit<=0||!Double.isFinite(total)||total<=0){msg(p,"Sklep nie skupuje tego przedmiotu.");return;}
            ItemStack plain=new ItemStack(mat); int have=0; for(ItemStack it:p.getInventory().getStorageContents())if(it!=null&&it.isSimilar(plain))have+=it.getAmount();
            if(have<amount){msg(p,"Nie masz wystarczającej liczby przedmiotów.");return;}
            if (!economy.deposit(p.getUniqueId(),p.getName(),total)) { msg(p,"Nie można wypłacić tej kwoty — osiągnięto limit salda lub wystąpił błąd."); return; }
            int left=amount; for(int i=0;i<p.getInventory().getStorageContents().length&&left>0;i++){ItemStack it=p.getInventory().getItem(i);if(it==null||!it.isSimilar(plain))continue;int take=Math.min(left,it.getAmount());int remain=it.getAmount()-take;if(remain<=0)p.getInventory().setItem(i,null);else it.setAmount(remain);left-=take;}
            msg(p,"Sprzedano "+amount+"x "+mat.name()+" za &a"+String.format(Locale.US,"%.2f",total)+" OC.");
        } else msg(p,"Użycie: /shop <buy|sell> <MATERIAL> [ilość]");
    }
    private void handleAuction(CommandSender sender,String[] a) throws Exception {
        if(!player(sender))return; Player p=(Player)sender;
        if(a.length==0||a[0].equalsIgnoreCase("list")) {
            int page=1;if(a.length>1)try{page=Math.max(1,Integer.parseInt(a[1]));}catch(NumberFormatException ignored){}
            var listings=auction.list(page,10);msg(p,"&6Rynek graczy – strona "+page+":");
            if(listings.isEmpty())msg(p,"Brak aktywnych ofert.");
            for(var l:listings)msg(p,"&e#"+l.id()+" &f"+l.item().getAmount()+"x "+l.item().getType()+" &7od "+l.sellerName()+" &a"+String.format(Locale.US,"%.2f",l.price())+" OC &7| /ah buy "+l.id());
            msg(p,"Wystaw: /ah sell <cena>; kup: /ah buy <ID>; wycofaj: /ah cancel <ID>.");return;
        }
        if(a[0].equalsIgnoreCase("sell")) {
            if(a.length!=2){msg(p,"Użycie: /ah sell <cena>");return;} double price=parseAmount(a[1]); ItemStack hand=p.getInventory().getItemInMainHand();
            if(price<=0||hand.getType().isAir()){msg(p,"Podaj poprawną cenę i trzymaj przedmiot w ręce.");return;}
            int max=getConfig().getInt("auction.max-active-per-player",5); if(auction.list(1,1000).stream().filter(l->l.seller().equals(p.getUniqueId())).count()>=max){msg(p,"Osiągnięto limit aukcji: "+max);return;}
            long duration=getConfig().getLong("auction.duration-hours",48)*3600_000L; ItemStack escrow=hand.clone(); p.getInventory().setItemInMainHand(null); try { long id=auction.create(p.getUniqueId(),p.getName(),price,escrow,duration); msg(p,"Wystawiono przedmiot jako aukcję &e#"+id+"&r za &a"+String.format(Locale.US,"%.2f",price)+" OC."); } catch(Exception ex) { giveOrDrop(p,escrow); throw ex; } return;
        }
        if(a.length!=2){msg(p,"Użycie: /ah <list|sell|buy|cancel> [ID/cena]");return;} long id;try{id=Long.parseLong(a[1]);}catch(NumberFormatException ex){msg(p,"ID musi być liczbą.");return;}
        if(a[0].equalsIgnoreCase("cancel")) {var l=auction.get(id);if(l==null||!l.seller().equals(p.getUniqueId())){msg(p,"Nie znaleziono twojej aukcji.");return;} if(auction.deleteSeller(id,p.getUniqueId())){giveOrDrop(p,l.item());msg(p,"Wycofano aukcję #"+id+".");}return;}
        if(a[0].equalsIgnoreCase("buy")) {
            var l=auction.get(id);if(l==null){msg(p,"Ta aukcja wygasła lub nie istnieje.");return;}if(l.seller().equals(p.getUniqueId())){msg(p,"Nie możesz kupić własnej aukcji.");return;}
            var bought=auction.purchase(id,p.getUniqueId(),p.getName());
            if(bought==null){msg(p,"Nie udało się kupić aukcji: mogła wygasnąć, zostać kupiona albo masz za mało OC.");return;}
            giveOrDrop(p,bought.item());Player seller=Bukkit.getPlayer(bought.seller());if(seller!=null)msg(seller,"Sprzedano aukcję #"+id+" za &a"+bought.price()+" OC.");msg(p,"Kupiono aukcję #"+id+" za &a"+bought.price()+" OC.");return;
        }
        msg(p,"Użycie: /ah <list|sell|buy|cancel> [ID/cena]");
    }
    private double parseAmount(String s){try{double d=Double.parseDouble(s);return Double.isFinite(d)?Math.round(d*100.0)/100.0:-1;}catch(Exception e){return -1;}}
    @Override public List<String> onTabComplete(CommandSender s,Command c,String a,String[] args){
        String name=c.getName().toLowerCase(Locale.ROOT);
        if(name.equals("rtp")&&args.length==1)return List.of("overworld","nether","end");
        if(name.equals("shop")&&args.length==1)return List.of("list","buy","sell");
        if(name.equals("ah")&&args.length==1)return List.of("list","sell","buy","cancel");
        if(name.equals("oc")&&args.length==1)return List.of("cheque","coin");
        if(name.equals("weapon")&&args.length==1)return List.of("give");
        if(name.equals("weapon")&&args.length==3)return List.of("inferno","tidal","windmace","terra");
        if(name.equals("shop")&&args.length==2&&(args[0].equalsIgnoreCase("buy")||args[0].equalsIgnoreCase("sell")))return getConfig().getConfigurationSection("shop.items")==null?Collections.emptyList():new ArrayList<>(getConfig().getConfigurationSection("shop.items").getKeys(false));
        return Collections.emptyList();
    }
}
