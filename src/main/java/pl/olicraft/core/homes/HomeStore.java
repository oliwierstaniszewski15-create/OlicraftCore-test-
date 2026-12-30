package pl.olicraft.core.homes;
import org.bukkit.*;import java.sql.*;import java.io.File;import java.util.*;
public final class HomeStore implements AutoCloseable {
 private final Connection db;
 public HomeStore(File f)throws SQLException{db=DriverManager.getConnection("jdbc:sqlite:"+f.getAbsolutePath());try(Statement s=db.createStatement()){s.executeUpdate("CREATE TABLE IF NOT EXISTS homes(uuid TEXT,name TEXT,world TEXT,x REAL,y REAL,z REAL,yaw REAL,pitch REAL,PRIMARY KEY(uuid,name))");}}
 public synchronized void set(UUID id,String n,Location l)throws SQLException{try(PreparedStatement p=db.prepareStatement("INSERT OR REPLACE INTO homes VALUES(?,?,?,?,?,?,?,?)")){p.setString(1,id.toString());p.setString(2,n.toLowerCase(Locale.ROOT));p.setString(3,l.getWorld().getName());p.setDouble(4,l.getX());p.setDouble(5,l.getY());p.setDouble(6,l.getZ());p.setFloat(7,l.getYaw());p.setFloat(8,l.getPitch());p.executeUpdate();}}
 public synchronized Location get(UUID id,String n)throws SQLException{try(PreparedStatement p=db.prepareStatement("SELECT * FROM homes WHERE uuid=? AND name=?")){p.setString(1,id.toString());p.setString(2,n.toLowerCase(Locale.ROOT));try(ResultSet r=p.executeQuery()){if(!r.next())return null;World w=Bukkit.getWorld(r.getString("world"));return w==null?null:new Location(w,r.getDouble("x"),r.getDouble("y"),r.getDouble("z"),(float)r.getDouble("yaw"),(float)r.getDouble("pitch"));}}}
 public synchronized boolean hasHome(UUID id,String n)throws SQLException{return get(id,n)!=null;}
 public synchronized int count(UUID id)throws SQLException{return names(id).size();}
 public synchronized List<String> names(UUID id)throws SQLException{List<String> a=new ArrayList<>();try(PreparedStatement p=db.prepareStatement("SELECT name FROM homes WHERE uuid=? ORDER BY name")){p.setString(1,id.toString());try(ResultSet r=p.executeQuery()){while(r.next())a.add(r.getString(1));}}return a;}
 public synchronized boolean delete(UUID id,String n)throws SQLException{try(PreparedStatement p=db.prepareStatement("DELETE FROM homes WHERE uuid=? AND name=?")){p.setString(1,id.toString());p.setString(2,n.toLowerCase(Locale.ROOT));return p.executeUpdate()>0;}}
 public void close(){try{db.close();}catch(SQLException ignored){}}
}
