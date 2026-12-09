package com.example.tukumo_tyou.portfolio;

import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

@Profile("portfolio")
@ControllerAdvice
public class PortfolioWebConfiguration {
    public PortfolioWebConfiguration(@Value("${spring.datasource.username}") String username) {
        if (username.isBlank() || "root".equalsIgnoreCase(username.trim())) {
            throw new IllegalStateException("The portfolio profile requires a dedicated database reader.");
        }
    }

    @ModelAttribute("portfolioReadOnly")
    boolean readOnly() {
        return true;
    }

    @Bean
    InitializingBean verifyPortfolioDatabase(JdbcTemplate database) {
        return () -> {
            Boolean demo = database.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM app_users WHERE user_id = 1
                        AND username = 'portfolio_demo' AND enabled = FALSE)
                    """, Boolean.class);
            if (!Boolean.TRUE.equals(demo)) throw new IllegalStateException("The isolated demo owner is missing.");
        };
    }

    @Bean
    Filter portfolioReadOnlyFilter() {
        return (request, response, chain) -> {
            var httpRequest = (HttpServletRequest) request;
            var httpResponse = (HttpServletResponse) response;
            String method = httpRequest.getMethod();
            if ("GET".equals(method) || "HEAD".equals(method)) {
                chain.doFilter(request, response);
            } else {
                httpResponse.sendError(HttpServletResponse.SC_FORBIDDEN, "Read-only portfolio demo");
            }
        };
    }
}
