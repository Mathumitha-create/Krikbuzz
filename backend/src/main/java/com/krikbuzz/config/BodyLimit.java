package com.krikbuzz.config;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.*;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class BodyLimit extends OncePerRequestFilter {
  protected void doFilterInternal(HttpServletRequest r, HttpServletResponse s, FilterChain c)
      throws ServletException, IOException {
    if (r.getContentLengthLong() > 16384) {
      s.sendError(413);
      return;
    }
    c.doFilter(
        new HttpServletRequestWrapper(r) {
          @Override
          public ServletInputStream getInputStream() throws IOException {
            var in = super.getInputStream();
            return new ServletInputStream() {
              int count;

              public boolean isFinished() {
                return in.isFinished();
              }

              public boolean isReady() {
                return in.isReady();
              }

              public void setReadListener(ReadListener l) {
                in.setReadListener(l);
              }

              public int read() throws IOException {
                int b = in.read();
                if (b >= 0 && ++count > 16384) throw new IOException("Body too large");
                return b;
              }
            };
          }
        },
        s);
  }
}
