package org.adarsha.utils;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
public final class Json {
  private Json() {}
  public static Map<String,String> readObject(Reader reader) throws IOException {
    StringBuilder b=new StringBuilder(); char[] c=new char[2048]; int n; while((n=reader.read(c))!=-1){b.append(c,0,n);if(b.length()>20000)throw new IOException("Request too large");}
    Map<String,String> m=new LinkedHashMap<>(); String s=b.toString().trim(); if(!s.startsWith("{")||!s.endsWith("}"))throw new IOException("Expected JSON object");
    java.util.regex.Matcher x=java.util.regex.Pattern.compile("\"((?:\\\\.|[^\"\\\\])*)\"\\s*:\\s*(?:\"((?:\\\\.|[^\"\\\\])*)\"|(null|true|false|-?\\d+(?:\\.\\d+)?))").matcher(s);
    while(x.find()){String k=unescape(x.group(1));String v=x.group(2)!=null?unescape(x.group(2)):("null".equals(x.group(3))?"":x.group(3));m.put(k,v);}
    return m;
  }
  private static String unescape(String s){return s.replace("\\\\n","\n").replace("\\\\r","\r").replace("\\\\t","\t").replace("\\\\\"","\"").replace("\\\\\\\\","\\\\");}
  public static String quote(String s){if(s==null)return "null";return "\""+s.replace("\\\\","\\\\\\\\").replace("\"","\\\\\"").replace("\r","\\\\r").replace("\n","\\\\n")+"\"";}
  public static void send(jakarta.servlet.http.HttpServletResponse r,int status,String json)throws IOException{r.setStatus(status);r.setCharacterEncoding("UTF-8");r.setContentType("application/json;charset=UTF-8");r.getWriter().write(json);}
}
