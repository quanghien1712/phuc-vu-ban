package vn.phucvuban.staff;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.web.filter.OncePerRequestFilter;
import vn.phucvuban.web.ApiProblem;

@Configuration
@EnableMethodSecurity
class SecurityConfiguration {
    @Bean
    PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }

    @Bean
    HttpSessionSecurityContextRepository securityContexts() { return new HttpSessionSecurityContextRepository(); }

    @Bean
    HttpSessionCsrfTokenRepository csrfTokens() { return new HttpSessionCsrfTokenRepository(); }

    @Bean
    SecurityFilterChain security(HttpSecurity http, ObjectMapper json, SessionActivity activity,
                                 HttpSessionSecurityContextRepository contexts, HttpSessionCsrfTokenRepository tokens, StaffService staff) throws Exception {
        http.securityContext(config -> config.securityContextRepository(contexts))
            .csrf(config -> config.csrfTokenRepository(tokens))
            .requestCache(cache -> cache.disable())
            .logout(logout -> logout.logoutUrl("/api/v1/auth/logout")
                .logoutSuccessHandler((request, response, authentication) -> response.setStatus(204)))
            .exceptionHandling(errors -> errors
                .authenticationEntryPoint((request, response, error) -> send(response, json, HttpStatus.UNAUTHORIZED,
                    "SESSION_REQUIRED", "Hãy đăng nhập để tiếp tục."))
                .accessDeniedHandler((request, response, error) -> send(response, json, HttpStatus.FORBIDDEN,
                    "ACCESS_DENIED", "Không có quyền hoặc phiên xác thực đã thay đổi.")))
            .authorizeHttpRequests(routes -> routes
                .requestMatchers("/", "/index.html", "/assets/**", "/error").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/auth/csrf", "/api/v1/auth/session").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll()
                .anyRequest().authenticated())
            .addFilterAfter(new OncePerRequestFilter() {
                @Override
                protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                    throws ServletException, IOException {
                    var authentication = SecurityContextHolder.getContext().getAuthentication();
                    if (authentication != null && authentication.getPrincipal() instanceof Employee actor && request.getRequestURI().startsWith("/api/")) {
                        var session = request.getSession(false);
                        if (!activity.active(session) || !staff.active(actor)) {
                            SecurityContextHolder.clearContext();
                            if (session != null) {
                                try { session.invalidate(); } catch (IllegalStateException ignored) { /* Already expired. */ }
                            }
                            send(response, json, HttpStatus.UNAUTHORIZED, "SESSION_EXPIRED", "Phiên đã hết hạn. Hãy đăng nhập lại.");
                            return;
                        }
                    }
                    chain.doFilter(request, response);
                }
            }, SecurityContextHolderFilter.class);
        return http.build();
    }

    private static void send(HttpServletResponse response, ObjectMapper json, HttpStatus status, String code, String detail)
        throws IOException {
        response.setStatus(status.value());
        response.setContentType("application/problem+json");
        json.writeValue(response.getOutputStream(), new ApiProblem(status, code, detail).body());
    }
}
