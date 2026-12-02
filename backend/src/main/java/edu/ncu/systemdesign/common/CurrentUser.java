package edu.ncu.systemdesign.common;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
public class CurrentUser {
    public int id() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof Jwt jwt)) {
            throw new AppException(HttpStatus.UNAUTHORIZED, "需要登入");
        }
        Object value = jwt.getClaim("id");
        if (!(value instanceof Number number)) {
            throw new AppException(HttpStatus.FORBIDDEN, "登入憑證無效");
        }
        return number.intValue();
    }
}
