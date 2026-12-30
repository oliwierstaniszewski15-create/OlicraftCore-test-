package pl.olicraft.core.economy;

import java.io.File;
import java.sql.*;
import java.util.*;

public final class EconomyStore implements AutoCloseable {
    private static final double MAX_BALANCE = 1_000_000_000_000d;
    private final Connection db;
    public record Entry(String name, double balance) {}
    public EconomyStore(File file) throws SQLException {
        db = DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
        try (Statement s = db.createStatement()) {
            s.executeUpdate("PRAGMA journal_mode=WAL");
            s.executeUpdate("PRAGMA foreign_keys=ON");
            s.executeUpdate("PRAGMA busy_timeout=5000");
            s.executeUpdate("PRAGMA synchronous=FULL");
            s.executeUpdate("CREATE TABLE IF NOT EXISTS balances(uuid TEXT PRIMARY KEY,name TEXT NOT NULL,balance REAL NOT NULL DEFAULT 0 CHECK(balance>=0))");
            s.executeUpdate("CREATE TABLE IF NOT EXISTS cheques(id TEXT PRIMARY KEY,amount REAL NOT NULL CHECK(amount>0),issuer TEXT NOT NULL,redeemed INTEGER NOT NULL DEFAULT 0,created_at INTEGER NOT NULL)");
        }
    }
    private boolean valid(double n) { return Double.isFinite(n) && n > 0 && n <= MAX_BALANCE; }
    private void ensure(UUID id, String name) throws SQLException {
        try (PreparedStatement p=db.prepareStatement("INSERT OR IGNORE INTO balances(uuid,name,balance) VALUES(?,?,0)")) { p.setString(1,id.toString()); p.setString(2,name); p.executeUpdate(); }
        try (PreparedStatement p=db.prepareStatement("UPDATE balances SET name=? WHERE uuid=?")) { p.setString(1,name); p.setString(2,id.toString()); p.executeUpdate(); }
    }
    public synchronized double balance(UUID id) throws SQLException {
        try (PreparedStatement p=db.prepareStatement("SELECT balance FROM balances WHERE uuid=?")) { p.setString(1,id.toString()); try(ResultSet r=p.executeQuery()){ return r.next()?r.getDouble(1):0; } }
    }
    public synchronized boolean deposit(UUID id,String name,double amount) throws SQLException {
        if(!valid(amount)) return false;
        db.setAutoCommit(false);
        try { ensure(id,name); try(PreparedStatement p=db.prepareStatement("UPDATE balances SET balance=balance+? WHERE uuid=? AND balance<=?")){p.setDouble(1,amount);p.setString(2,id.toString());p.setDouble(3,MAX_BALANCE-amount);if(p.executeUpdate()!=1){db.rollback();return false;}} db.commit(); return true; }
        catch(SQLException|RuntimeException e){db.rollback();throw e;} finally{db.setAutoCommit(true);}
    }
    public synchronized boolean withdraw(UUID id,String name,double amount) throws SQLException {
        if(!valid(amount)) return false;
        db.setAutoCommit(false);
        try { ensure(id,name); try(PreparedStatement p=db.prepareStatement("UPDATE balances SET balance=balance-? WHERE uuid=? AND balance>=?")){p.setDouble(1,amount);p.setString(2,id.toString());p.setDouble(3,amount);if(p.executeUpdate()!=1){db.rollback();return false;}} db.commit();return true; }
        catch(SQLException|RuntimeException e){db.rollback();throw e;} finally{db.setAutoCommit(true);}
    }
    public synchronized boolean transfer(UUID from,String fromName,UUID to,String toName,double amount) throws SQLException {
        if(from.equals(to)||!valid(amount)) return false;
        db.setAutoCommit(false);
        try { ensure(from,fromName);ensure(to,toName);
            try(PreparedStatement p=db.prepareStatement("UPDATE balances SET balance=balance-? WHERE uuid=? AND balance>=?")){p.setDouble(1,amount);p.setString(2,from.toString());p.setDouble(3,amount);if(p.executeUpdate()!=1){db.rollback();return false;}}
            try(PreparedStatement p=db.prepareStatement("UPDATE balances SET balance=balance+? WHERE uuid=? AND balance<=?")){p.setDouble(1,amount);p.setString(2,to.toString());p.setDouble(3,MAX_BALANCE-amount);if(p.executeUpdate()!=1){db.rollback();return false;}}
            db.commit();return true;
        } catch(SQLException|RuntimeException e){db.rollback();throw e;} finally{db.setAutoCommit(true);}
    }
    public synchronized String createCheque(UUID issuer,String name,double amount) throws SQLException {
        if(!valid(amount)) return null; String id=UUID.randomUUID().toString();
        db.setAutoCommit(false);
        try { ensure(issuer,name);
            try(PreparedStatement p=db.prepareStatement("UPDATE balances SET balance=balance-? WHERE uuid=? AND balance>=?")){p.setDouble(1,amount);p.setString(2,issuer.toString());p.setDouble(3,amount);if(p.executeUpdate()!=1){db.rollback();return null;}}
            try(PreparedStatement p=db.prepareStatement("INSERT INTO cheques(id,amount,issuer,redeemed,created_at) VALUES(?,?,?,0,?)")){p.setString(1,id);p.setDouble(2,amount);p.setString(3,issuer.toString());p.setLong(4,System.currentTimeMillis());p.executeUpdate();}
            db.commit();return id;
        } catch(SQLException|RuntimeException e){db.rollback();throw e;} finally{db.setAutoCommit(true);}
    }
    public synchronized boolean redeemCheque(String id,UUID receiver,String name) throws SQLException {
        db.setAutoCommit(false);
        try { ensure(receiver,name); double amount;
            try(PreparedStatement p=db.prepareStatement("SELECT amount FROM cheques WHERE id=? AND redeemed=0")){p.setString(1,id);try(ResultSet r=p.executeQuery()){if(!r.next()){db.rollback();return false;}amount=r.getDouble(1);}}
            try(PreparedStatement p=db.prepareStatement("UPDATE cheques SET redeemed=1 WHERE id=? AND redeemed=0")){p.setString(1,id);if(p.executeUpdate()!=1){db.rollback();return false;}}
            try(PreparedStatement p=db.prepareStatement("UPDATE balances SET balance=balance+? WHERE uuid=? AND balance<=?")){p.setDouble(1,amount);p.setString(2,receiver.toString());p.setDouble(3,MAX_BALANCE-amount);if(p.executeUpdate()!=1){db.rollback();return false;}}
            db.commit();return true;
        } catch(SQLException|RuntimeException e){db.rollback();throw e;} finally{db.setAutoCommit(true);}
    }
    public synchronized List<Entry> top(int n) throws SQLException {
        List<Entry> out=new ArrayList<>(); try(PreparedStatement p=db.prepareStatement("SELECT name,balance FROM balances ORDER BY balance DESC LIMIT ?")){p.setInt(1,Math.max(1,Math.min(100,n)));try(ResultSet r=p.executeQuery()){while(r.next())out.add(new Entry(r.getString(1),r.getDouble(2)));}}return out;
    }
    @Override public void close(){try{db.close();}catch(SQLException ignored){}}
}
