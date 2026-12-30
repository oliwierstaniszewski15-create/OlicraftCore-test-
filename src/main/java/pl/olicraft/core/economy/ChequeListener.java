package pl.olicraft.core.economy;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;

public final class ChequeListener implements Listener {
    private final JavaPlugin plugin; private final EconomyStore store;
    private final NamespacedKey chequeKey, coinKey;
    public ChequeListener(JavaPlugin p,EconomyStore s){plugin=p;store=s;chequeKey=new NamespacedKey(p,"olicoin_cheque");coinKey=new NamespacedKey(p,"olicoin_coin");}
    public ItemStack create(String id,double amount){return token(id,amount,false);}
    public ItemStack createCoin(String id,double amount){return token(id,amount,true);}
    private ItemStack token(String id,double amount,boolean coin){
        ItemStack item=new ItemStack(coin?Material.GOLD_NUGGET:Material.PAPER); ItemMeta meta=item.getItemMeta();
        meta.setDisplayName(coin?ChatColor.GOLD+"Moneta OliCoin":ChatColor.GOLD+"Czek OliCoin");
        meta.setLore(List.of(ChatColor.GRAY+"Wartość: "+ChatColor.GREEN+String.format(Locale.US,"%.2f OC",amount),ChatColor.DARK_GRAY+"PPM – realizacja"));
        meta.getPersistentDataContainer().set(coin?coinKey:chequeKey,PersistentDataType.STRING,id); item.setItemMeta(meta); return item;
    }
    @EventHandler public void use(PlayerInteractEvent e){
        if(e.getAction()!=Action.RIGHT_CLICK_AIR&&e.getAction()!=Action.RIGHT_CLICK_BLOCK)return;
        ItemStack item=e.getItem(); if(item==null||!item.hasItemMeta())return;
        var pdc=item.getItemMeta().getPersistentDataContainer();
        String id=pdc.get(chequeKey,PersistentDataType.STRING); if(id==null)id=pdc.get(coinKey,PersistentDataType.STRING); if(id==null)return;
        e.setCancelled(true); Player p=e.getPlayer();
        try { if(store.redeemCheque(id,p.getUniqueId(),p.getName())){item.setAmount(item.getAmount()-1);p.sendMessage(ChatColor.GREEN+"Zrealizowano token OliCoin!");}
            else p.sendMessage(ChatColor.RED+"Ten token jest nieważny lub został już zrealizowany.");
        } catch(SQLException ex){plugin.getLogger().severe("OliCoin token redemption: "+ex.getMessage());p.sendMessage(ChatColor.RED+"Błąd realizacji – skontaktuj się z administracją.");}
    }
}
