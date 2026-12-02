package edu.ncu.systemdesign.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
@Order(Ordered.LOWEST_PRECEDENCE - 10)
public class AuthRateLimitFilter extends OncePerRequestFilter {
    private record Window(long startedAtMillis, int count) {}
    private final int maxRequests;
    private final long windowMillis;
    private final Map<String, Window> windows = new LinkedHashMap<>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Window> eldest) {
            return size() > 10_000;
        }
    };

    public AuthRateLimitFilter(@Value("${app.auth-rate-limit.max-requests:300}") int maxRequests,
            @Value("${app.auth-rate-limit.window-seconds:900}") long windowSeconds) {
        this.maxRequests = maxRequests;
        this.windowMillis = windowSeconds * 1000;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!"POST".equals(request.getMethod())) return true;
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return !path.equals("/api/auth/login") && !path.equals("/api/auth/register")
                && !path.equals("/api/auth/forgot-password")
                && !path.equals("/api/auth/reset-password")
                && !path.equals("/api/auth/verify-email");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        long now = System.currentTimeMillis();
        boolean limited;
        synchronized (windows) {
            Window previous = windows.get(request.getRemoteAddr());
            if (previous == null || now - previous.startedAtMillis() >= windowMillis) {
                windows.put(request.getRemoteAddr(), new Window(now, 1));
                limited = false;
            } else {
                limited = previous.count() >= maxRequests;
                if (!limited) {
                    windows.put(request.getRemoteAddr(), new Window(previous.startedAtMillis(), previous.count() + 1));
                }
            }
        }
        if (limited) {
            response.setStatus(429);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"message\":\"登入嘗試次數過多，為保護帳戶安全，請稍後再試。\"}");
            return;
        }
        chain.doFilter(request, response);
    }
}
