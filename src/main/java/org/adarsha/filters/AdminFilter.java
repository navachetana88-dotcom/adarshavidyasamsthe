package org.adarsha.filters;

import java.io.IOException;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

@WebFilter(urlPatterns = {
    "/api/admin/*", "/api/announcements", "/api/gallery", "/api/gallery/*",
    "/api/management", "/api/management/*", "/api/contact"})
public class AdminFilter implements Filter {
  @Override
  public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
      throws IOException, ServletException {
    HttpServletRequest req = (HttpServletRequest) request;
    HttpServletResponse res = (HttpServletResponse) response;
    String path = req.getRequestURI().substring(req.getContextPath().length());
    boolean publicRead = "GET".equals(req.getMethod())
        && ("/api/contact".equals(path)
            || "/api/announcements".equals(path)
            || "/api/gallery".equals(path)
            || path.matches("/api/gallery/image/(campus|activities)/[0-9]+")
            || "/api/management".equals(path)
            || path.matches("/api/management/image/[0-9]+"));
    if (publicRead) {
      chain.doFilter(request, response);
      return;
    }

    HttpSession session = req.getSession(false);
    if (session == null || session.getAttribute("adminId") == null) {
      res.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
      res.setContentType("application/json;charset=UTF-8");
      res.getWriter().write("{\"message\":\"Authentication required\"}");
      return;
    }
    chain.doFilter(request, response);
  }
}
