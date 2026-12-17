package vn.vifarm.core.auth;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;

@Configuration
class SecurityConfig {
    @Bean
    AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
        return configuration.getAuthenticationManager();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    UserDetailsService userDetailsService(AppUserRepository users, ManagerRepository managers) {
        return email -> {
            AppUser account = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new UsernameNotFoundException(email));
            if (!managers.existsById(account.id)) throw new UsernameNotFoundException(email);
            return User.withUsername(account.email)
                .password(account.passwordHash)
                .roles("MANAGER")
                .disabled(!"ACTIVE".equals(account.accountStatus))
                .build();
        };
    }

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        return http
            .csrf(csrf -> csrf
                .csrfTokenRepository(new HttpSessionCsrfTokenRepository())
                .ignoringRequestMatchers(request -> {
                    String header = request.getHeader("Authorization");
                    if (header == null || !header.startsWith("Basic ")) return false;
                    String fetchSite = request.getHeader("Sec-Fetch-Site");
                    if (fetchSite != null) {
                        return "same-origin".equals(fetchSite) || "none".equals(fetchSite);
                    }
                    String origin = request.getHeader("Origin");
                    if (origin == null) return true;
                    try {
                        return java.net.URI.create(origin).getAuthority().equalsIgnoreCase(
                            request.getHeader("Host"));
                    } catch (IllegalArgumentException ex) {
                        return false;
                    }
                }))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.GET, "/api/health").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/auth/csrf").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                .anyRequest().hasRole("MANAGER"))
            .httpBasic(basic -> basic.authenticationEntryPoint((request, response, authException) ->
                response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized")))
            .build();
    }
}
