package com.example.tukumo_tyou;

import java.io.IOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import javax.sql.DataSource;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.rememberme.JdbcTokenRepositoryImpl;
import org.springframework.security.web.authentication.rememberme.PersistentTokenBasedRememberMeServices;
import org.springframework.security.web.authentication.rememberme.RememberMeAuthenticationFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
class AccountSecurity {
    @Bean
    @Profile("!portfolio")
    PasswordEncoder passwords() {
        // 12 is the BCrypt work factor, independent of the minimum password length.
        var bcrypt = new BCryptPasswordEncoder(12);
        return new PasswordEncoder() {
            @Override public String encode(CharSequence raw) {
                if (!PasswordPolicy.fitsBcrypt(raw)) throw new IllegalArgumentException("合言葉はUTF-8で72バイト以下です。");
                return bcrypt.encode(raw);
            }
            @Override public boolean matches(CharSequence raw, String encoded) {
                return PasswordPolicy.fitsBcrypt(raw) && bcrypt.matches(raw, encoded);
            }
            @Override public boolean upgradeEncoding(String encoded) {
                return bcrypt.upgradeEncoding(encoded);
            }
        };
    }

    @Bean
    @Profile("!portfolio")
    SecurityFilterChain accountChain(HttpSecurity http, AccountService accounts, DataSource dataSource,
                                    @Value("${app.auth.remember-duration:30d}") Duration duration,
                                    @Value("${server.servlet.session.cookie.secure:false}") boolean secure) throws Exception {
        int seconds = Math.toIntExact(duration.toSeconds());
        if (seconds <= 0) throw new IllegalArgumentException("Remember-me duration must be positive");
        var repository = new JdbcTokenRepositoryImpl();
        repository.setDataSource(dataSource);
        var key = RememberMeKey.load();
        var remember = new PersistentTokenBasedRememberMeServices(key, accounts, repository);
        var api = PathPatternRequestMatcher.withDefaults().matcher("/api/**");
        var unauthorized = new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED);
        var loginPage = new LoginUrlAuthenticationEntryPoint("/login");
        remember.setTokenValiditySeconds(seconds);
        remember.setUseSecureCookie(secure);
        remember.setCookieCustomizer(cookie -> {
            cookie.setHttpOnly(true);
            cookie.setAttribute("SameSite", "Lax");
        });
        return http.authorizeHttpRequests(auth -> auth
                        .requestMatchers("/mcp", "/mcp/**", "/sse", "/sse/**").denyAll()
                        .requestMatchers("/login", "/register", "/css/**", "/images/**", "/js/pwa.js", "/js/account-form.js",
                                "/manifest.json", "/sw.js", "/offline.html", "/error").permitAll()
                        .anyRequest().authenticated())
                .formLogin(form -> form.loginPage("/login").defaultSuccessUrl("/", true))
                .rememberMe(config -> config.key(key).rememberMeServices(remember))
                .logout(config -> config.logoutSuccessUrl("/login?logout").deleteCookies("JSESSIONID"))
                .requestCache(AbstractHttpConfigurer::disable)
                .exceptionHandling(config -> config.authenticationEntryPoint((request, response, failure) -> {
                    if (api.matches(request)) unauthorized.commence(request, response, failure);
                    else loginPage.commence(request, response, failure);
                }))
                .addFilterBefore(new AttemptLimit(), UsernamePasswordAuthenticationFilter.class)
                .addFilterAfter(new VerifyAccount(accounts), RememberMeAuthenticationFilter.class)
                .build();
    }

    @Bean
    @Profile("portfolio")
    SecurityFilterChain portfolioChain(HttpSecurity http) throws Exception {
        return http.authorizeHttpRequests(auth -> auth
                        .requestMatchers("/mcp", "/mcp/**", "/sse", "/sse/**", "/login", "/register", "/logout").denyAll()
                        .anyRequest().permitAll())
                .anonymous(config -> config.principal(AccountScope.DEMO))
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .build();
    }

    private static final class VerifyAccount extends OncePerRequestFilter {
        private final AccountService accounts;

        VerifyAccount(AccountService accounts) { this.accounts = accounts; }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            var auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.getPrincipal() instanceof AccountScope.Principal account && !accounts.isCurrent(account)) {
                SecurityContextHolder.clearContext();
                var session = request.getSession(false);
                if (session != null) session.invalidate();
            }
            chain.doFilter(request, response);
        }
    }

    private static final class AttemptLimit extends OncePerRequestFilter {
        private static final long WINDOW = Duration.ofMinutes(10).toMillis();
        private final Map<String, Window> attempts = new HashMap<>();
        private record Window(long expires, int count) {}

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            String path = request.getServletPath();
            if ("POST".equals(request.getMethod()) && ("/login".equals(path) || "/register".equals(path)
                    || "/account/profile".equals(path) || "/account/password".equals(path)
                    || "/account/delete".equals(path))) {
                String address = request.getRemoteAddr();
                if (!allow(path + ":" + address, "/login".equals(path) ? 40 : 10)
                        || ("/login".equals(path) && !allow("account:" + AccountService.normalize(
                                java.util.Objects.toString(request.getParameter("username"), "")), 10))) {
                    response.setHeader("Retry-After", "600");
                    response.sendError(429, "しばらく時間をおいて再度お試しください。");
                    return;
                }
            }
            chain.doFilter(request, response);
        }

        private synchronized boolean allow(String key, int limit) {
            long now = System.currentTimeMillis();
            Window window = attempts.get(key);
            if (window != null && window.expires() > now) {
                if (window.count() >= limit) return false;
                attempts.put(key, new Window(window.expires(), window.count() + 1));
                return true;
            }
            if (attempts.size() >= 4096) attempts.values().removeIf(value -> value.expires() <= now);
            if (attempts.size() >= 4096) return false;
            attempts.put(key, new Window(now + WINDOW, 1));
            return true;
        }
    }
}
