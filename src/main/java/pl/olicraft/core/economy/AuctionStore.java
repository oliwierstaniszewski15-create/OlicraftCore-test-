package pl.olicraft.core.economy;

import org.bukkit.inventory.ItemStack;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;
import java.io.*;
import java.sql.*;
import java.util.*;

/** Persistent player auction listings. Item payloads are Bukkit-serialized and stored in SQLite. */
public final class AuctionStore implements AutoCloseable {
    public record Listing(long id, UUID seller, String sellerName, double price, ItemStack item, long expiresAt) {}
    private final Connection db;
    public AuctionStore(File file) throws SQLException {
        db=DriverManager.getConnection("jdbc:sqlite:"+file.getAbsolutePath());
        try(Statement s=db.createStatement()){
            s.executeUpdate("PRAGMA busy_timeout=5000");
            s.executeUpdate("PRAGMA synchronous=FULL");
            s.executeUpdate("CREATE TABLE IF NOT EXISTS ah_listings(id INTEGER PRIMARY KEY AUTOINCREMENT,seller_uuid TEXT NOT NULL,seller_name TEXT NOT NULL,price REAL NOT NULL,item_blob TEXT NOT NULL,created_at INTEGER NOT NULL,expires_at INTEGER NOT NULL)");
        }
    }
    private String encode(ItemStack item) throws IOException {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(BukkitObjectOutputStream out=new BukkitObjectOutputStream(bytes)){out.writeObject(item.clone());}
        return Base64.getEncoder().encodeToString(bytes.toByteArray());
    }
    private ItemStack decode(String data) throws IOException,ClassNotFoundException {
        byte[] bytes=Base64.getDecoder().decode(data);
        try(BukkitObjectInputStream in=new BukkitObjectInputStream(new ByteArrayInputStream(bytes))){return (ItemStack)in.readObject();}
    }
    public synchronized long create(UUID seller,String name,double price,ItemStack item,long durationMillis) throws SQLException,IOException {
        if (!Double.isFinite(price) || price <= 0 || price > 1_000_000_000_000d || item == null || item.getType().isAir() || durationMillis <= 0) throw new IllegalArgumentException("Nieprawidłowa aukcja");
        long now=System.currentTimeMillis();
        try(PreparedStatement p=db.prepareStatement("INSERT INTO ah_listings(seller_uuid,seller_name,price,item_blob,created_at,expires_at) VALUES(?,?,?,?,?,?)",Statement.RETURN_GENERATED_KEYS)){
            p.setString(1,seller.toString());p.setString(2,name);p.setDouble(3,price);p.setString(4,encode(item));p.setLong(5,now);p.setLong(6,now+durationMillis);p.executeUpdate();
            try(ResultSet r=p.getGeneratedKeys()){if(r.next())return r.getLong(1);}
        } throw new SQLException("Nie otrzymano ID aukcji");
    }
    public synchronized List<Listing> list(int page,int pageSize) throws SQLException,IOException,ClassNotFoundException {
        List<Listing> out=new ArrayList<>();
        try(PreparedStatement p=db.prepareStatement("SELECT * FROM ah_listings WHERE expires_at>? ORDER BY id DESC LIMIT ? OFFSET ?")){
            p.setLong(1,System.currentTimeMillis());p.setInt(2,pageSize);p.setInt(3,(Math.max(1,page)-1)*pageSize);
            try(ResultSet r=p.executeQuery()){while(r.next())out.add(new Listing(r.getLong("id"),UUID.fromString(r.getString("seller_uuid")),r.getString("seller_name"),r.getDouble("price"),decode(r.getString("item_blob")),r.getLong("expires_at")));}
        }return out;
    }
    public synchronized Listing get(long id) throws SQLException,IOException,ClassNotFoundException {
        try(PreparedStatement p=db.prepareStatement("SELECT * FROM ah_listings WHERE id=?")){p.setLong(1,id);try(ResultSet r=p.executeQuery()){if(!r.next())return null;return new Listing(r.getLong("id"),UUID.fromString(r.getString("seller_uuid")),r.getString("seller_name"),r.getDouble("price"),decode(r.getString("item_blob")),r.getLong("expires_at"));}}
    }
    /** Transfers the listing and its payment in one SQLite transaction. */
    public synchronized Listing purchase(long id,UUID buyer,String buyerName) throws SQLException,IOException,ClassNotFoundException {
        db.setAutoCommit(false);
        try {
            Listing l;
            try(PreparedStatement q=db.prepareStatement("SELECT * FROM ah_listings WHERE id=? AND expires_at>?")){
                q.setLong(1,id);q.setLong(2,System.currentTimeMillis());
                try(ResultSet r=q.executeQuery()){
                    if(!r.next()){db.rollback();return null;}
                    l=new Listing(r.getLong("id"),UUID.fromString(r.getString("seller_uuid")),r.getString("seller_name"),r.getDouble("price"),decode(r.getString("item_blob")),r.getLong("expires_at"));
                }
            }
            if(l.seller().equals(buyer)){db.rollback();return null;}
            try(PreparedStatement ensure=db.prepareStatement("INSERT OR IGNORE INTO balances(uuid,name,balance) VALUES(?,?,0)")){ensure.setString(1,buyer.toString());ensure.setString(2,buyerName);ensure.executeUpdate();ensure.setString(1,l.seller().toString());ensure.setString(2,l.sellerName());ensure.executeUpdate();}
            try(PreparedStatement debit=db.prepareStatement("UPDATE balances SET balance=balance-? WHERE uuid=? AND balance>=?")){debit.setDouble(1,l.price());debit.setString(2,buyer.toString());debit.setDouble(3,l.price());if(debit.executeUpdate()!=1){db.rollback();return null;}}
            try(PreparedStatement credit=db.prepareStatement("UPDATE balances SET balance=balance+? WHERE uuid=? AND balance<=?")){credit.setDouble(1,l.price());credit.setString(2,l.seller().toString());credit.setDouble(3,1_000_000_000_000d-l.price());if(credit.executeUpdate()!=1){db.rollback();return null;}}
            try(PreparedStatement del=db.prepareStatement("DELETE FROM ah_listings WHERE id=?")){del.setLong(1,id);if(del.executeUpdate()!=1){db.rollback();return null;}}
            db.commit();return l;
        } catch(SQLException|IOException|ClassNotFoundException|RuntimeException ex){db.rollback();throw ex;} finally{db.setAutoCommit(true);}
    }
    public synchronized boolean delete(long id) throws SQLException {try(PreparedStatement p=db.prepareStatement("DELETE FROM ah_listings WHERE id=?")){p.setLong(1,id);return p.executeUpdate()==1;}}
    public synchronized int deleteSeller(long id,UUID seller) throws SQLException {try(PreparedStatement p=db.prepareStatement("DELETE FROM ah_listings WHERE id=? AND seller_uuid=?")){p.setLong(1,id);p.setString(2,seller.toString());return p.executeUpdate();}}
    @Override public void close(){try{db.close();}catch(SQLException ignored){}}
}
