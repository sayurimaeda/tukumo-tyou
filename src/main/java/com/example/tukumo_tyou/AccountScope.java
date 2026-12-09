package com.example.tukumo_tyou;

import java.util.List;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;

public final class AccountScope {
    static final Principal DEMO = new Principal(1L, "portfolio_demo", "", false, 0);

    private AccountScope() {}

    public static long id() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof Principal account) return account.id();
        throw new AccessDeniedException("Account scope is required");
    }

    record Principal(long id, String username, String hash, boolean enabled, long authVersion) implements UserDetails {
        @Override public String getUsername() { return username; }
        @Override public String getPassword() { return hash; }
        @Override public boolean isEnabled() { return enabled; }
        @Override public List<GrantedAuthority> getAuthorities() { return List.of(); }
        @Override public String toString() { return username; }
    }
}
