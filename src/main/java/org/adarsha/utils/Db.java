package org.adarsha.utils;
import java.sql.*;
public final class Db {
  private Db() {}
  public static Connection getConnection() throws SQLException {
    try {
      Class.forName("com.mysql.cj.jdbc.Driver");
    } catch (ClassNotFoundException e) {
      throw new SQLException("MySQL JDBC driver is not available.", e);
    }
    String url = System.getenv("ADARSHA_DB_URL");
    String user = System.getenv("ADARSHA_DB_USER");
    String pass = System.getenv("ADARSHA_DB_PASSWORD");
    if (url == null || user == null || pass == null) throw new SQLException("Database environment variables are not configured.");
    return DriverManager.getConnection(url, user, pass);
  }
}
