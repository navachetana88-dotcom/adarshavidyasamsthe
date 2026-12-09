package org.adarsha.filters;
import java.io.*; import jakarta.servlet.*; import jakarta.servlet.annotation.WebFilter;
@WebFilter("/*")
public class Utf8Filter implements Filter {
 public void doFilter(ServletRequest req, ServletResponse res, FilterChain chain)throws IOException,ServletException{req.setCharacterEncoding("UTF-8");res.setCharacterEncoding("UTF-8");chain.doFilter(req,res);}
}
