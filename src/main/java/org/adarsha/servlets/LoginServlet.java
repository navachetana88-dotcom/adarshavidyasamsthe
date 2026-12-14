package org.adarsha.servlets;
import org.adarsha.utils.*; import java.io.*; import java.sql.*; import java.security.*; import java.util.*; import javax.crypto.SecretKeyFactory; import jakarta.servlet.annotation.WebServlet; import jakarta.servlet.http.*;
@WebServlet(urlPatterns={"/api/login","/api/logout"})
public class LoginServlet extends HttpServlet {
 protected void doPost(HttpServletRequest req,HttpServletResponse res)throws IOException{
  if(req.getServletPath().endsWith("logout")){HttpSession s=req.getSession(false);if(s!=null)s.invalidate();Json.send(res,200,"{\"message\":\"Logged out\"}");return;}
  try{Map<String,String> m=Json.readObject(req.getReader());String user=m.getOrDefault("username","").trim(),pass=m.getOrDefault("password","");
   if(user.isBlank()||pass.isBlank()){Json.send(res,400,"{\"message\":\"Username and password are required\"}");return;}
   try(Connection c=Db.getConnection();PreparedStatement p=c.prepareStatement("SELECT id,password_hash FROM admin_users WHERE username=? AND active=TRUE")){p.setString(1,user);try(ResultSet r=p.executeQuery()){if(!r.next()||!verify(pass,r.getString(2))){Json.send(res,401,"{\"message\":\"Invalid credentials\"}");return;}HttpSession old=req.getSession(false);if(old!=null)old.invalidate();HttpSession s=req.getSession(true);s.setAttribute("adminId",r.getLong(1));s.setMaxInactiveInterval(20*60);try(PreparedStatement u=c.prepareStatement("UPDATE admin_users SET last_login_at=NOW() WHERE id=?")){u.setLong(1,r.getLong(1));u.executeUpdate();}Json.send(res,200,"{\"message\":\"Authenticated\"}");}}
  }catch(Exception e){getServletContext().log("Login failed",e);Json.send(res,500,"{\"message\":\"Login service unavailable\"}");}
 }
 private boolean verify(String pass,String encoded)throws Exception{String[] a=encoded.split("\\$");if(a.length!=3||!a[0].equals("PBKDF2"))return false;byte[] salt=Base64.getDecoder().decode(a[1]),expected=Base64.getDecoder().decode(a[2]);javax.crypto.spec.PBEKeySpec spec=new javax.crypto.spec.PBEKeySpec(pass.toCharArray(),salt,210000,expected.length*8);byte[] actual=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();return MessageDigest.isEqual(expected,actual);}
}
