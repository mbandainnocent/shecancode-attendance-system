package com.shecancode.attendence.auth.security;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

//    private final JwtAuthenticationFilter jwtAuthFilter;
//    private final AuthenticationProvider authenticationProvider;
////    private final AuthenticationEntryPoint authEntryPoint;
//    private final AccessDeniedHandler accessDeniedHandler;;
//
//    // ── ADD THIS LINE ──────────────────────────────────────────────────
//    private final UserDetailsService userDetailsService;
//    // ───────────────────────────────────────────────────────────────────
//
//    private final PasswordEncoder passwordEncoder;
//
//    // ── Public endpoints (no token required) ─────────────────────────────────
//    private static final String[] PUBLIC_URLS = {
//            "/api/v1/auth/**",          // login & register
//            "/h2-console/**",           // dev H2 console
//            "/swagger-ui/**",           // Swagger UI
//            "/swagger-ui.html",
//            "/v3/api-docs/**",
//            "/actuator/health"
//    };
//
//    @Bean
//    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
//        http
//                // 1. Disable CSRF (Stateless REST API handles token-based safety)
//                .csrf(AbstractHttpConfigurer::disable)
//
//                // 2. Clear out frame-options constraints safely for internal tool visibility (e.g. H2 console)
//                .headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()))
//
//                // 3. Keep application completely stateless (No HttpSessions created)
//                .sessionManagement(sess -> sess
//                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
//
//                // 4. Fine-grained Access Control Mapping
//                .authorizeHttpRequests(auth -> auth
//
//                        // ── Public Access ───────────────────────────────────────────
//                        .requestMatchers(PUBLIC_URLS).permitAll()
//
//                        // ── Cohort & Program Structures (ADMIN exclusive) ───────────
//                        .requestMatchers("/api/v1/cohorts/**").hasRole("ADMIN")
//                        .requestMatchers("/api/v1/programs/**").hasRole("ADMIN")
//
//                        // ── Student Mutation Management (ADMIN exclusive) ───────────
//                        .requestMatchers(HttpMethod.POST, "/api/v1/students/**").hasRole("ADMIN")
//                        .requestMatchers(HttpMethod.DELETE, "/api/v1/students/**").hasRole("ADMIN")
//                        .requestMatchers("/api/v1/students/lifecycle/**").hasRole("ADMIN")
//
//                        // ── Student Readings (Elevated Staff Access) ────────────────
//                        .requestMatchers(HttpMethod.GET, "/api/v1/students/**")
//                        .hasAnyRole("ADMIN", "TRAINER")
//
//                        // ── Attendance Submissions (Elevated Staff Access) ─────────
//                        .requestMatchers(HttpMethod.POST, "/api/v1/programs/*/cohorts/*/attendance/**")
//                        .hasAnyRole("ADMIN", "TRAINER")
//                        .requestMatchers(HttpMethod.PATCH, "/api/v1/programs/*/cohorts/*/attendance/**")
//                        .hasAnyRole("ADMIN", "TRAINER")
//
//                        // ── Attendance Extractions (Any Verified Token) ─────────────
//                        .requestMatchers(HttpMethod.GET, "/api/v1/programs/*/cohorts/*/attendance/**")
//                        .authenticated()
//
//                        // ── Core Account Adjustments (ADMIN exclusive) ──────────────
//                        .requestMatchers("/api/v1/users/**").hasRole("ADMIN")
//
//                        // ── Default Safe Catch-all Fallback ──────────────────────────
//                        .anyRequest().authenticated()
//                )
//
//                // 5. Wire custom backing authentication provider and order execution pipelines
//                .authenticationProvider(authenticationProvider)
//                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)
//
//                // 6. Handle failure delegation smoothly back to application JSON exceptions
//                .exceptionHandling(ex -> ex
//                        .authenticationEntryPoint(authEntryPoint)
//                        .accessDeniedHandler(accessDeniedHandler)
//                );
//        return http.build();
//    }
//
//    // ── Beans ─────────────────────────────────────────────────────────────────
//
//    @Bean
//    public PasswordEncoder passwordEncoder() {
//        return new BCryptPasswordEncoder();
//    }
//
//    @Bean
//    public AuthenticationProvider authenticationProvider() {
//        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
//        provider.setUserDetailsService(userDetailsService); // This will now resolve perfectly!
//        provider.setPasswordEncoder(passwordEncoder);
//        return provider;
//    }
//
//    @Bean
//    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
//        return config.getAuthenticationManager();
//    }
//

private final JwtAuthenticationFilter jwtAuthFilter;
    private final AuthenticationEntryPoint authEntryPoint;
    private final AccessDeniedHandler accessDeniedHandler;

    private static final String[] PUBLIC_URLS = {
            "/api/v1/auth/**",
            "/h2-console/**",
            "/swagger-ui/**",
            "/swagger-ui.html",
            "/v3/api-docs/**",
            "/actuator/health",
            "/error"
    };

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            AuthenticationProvider authenticationProvider
    ) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                // Uses the corsConfigurationSource bean; preflights are answered before authorization.
                .cors(cors -> { })

                .headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()))

                .sessionManagement(sess -> sess
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))

                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(PUBLIC_URLS).permitAll()

                        .requestMatchers("/api/v1/cohorts/**").hasRole("ADMIN")

                        // Cohorts and their groups: staff read them; only ADMIN sets them up. Checked here
                        // so a refused caller gets 403 before the request body is validated.
                        .requestMatchers(HttpMethod.GET, "/api/v1/cohort", "/api/v1/cohort/**")
                        .hasAnyRole("ADMIN", "TRAINER", "FINANCE")
                        .requestMatchers("/api/v1/cohort", "/api/v1/cohort/**").hasRole("ADMIN")

                        .requestMatchers("/api/v1/trainers/me/**").hasRole("TRAINER")
                        .requestMatchers("/api/v1/trainers/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/finance-users/**").hasRole("ADMIN")

                        // Student self-service (own profile) MUST come before the broader
                        // "/students/**" staff rules, otherwise first-match wins and a STUDENT
                        // is wrongly blocked (403) on their own /me endpoints.
                        .requestMatchers("/api/v1/students/me/**").hasRole("STUDENT")

                        // Admins and trainers add students to an existing cohort; every other
                        // student change (lifecycle, delete) stays ADMIN-only.
                        .requestMatchers(HttpMethod.POST, "/api/v1/students").hasAnyRole("ADMIN", "TRAINER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/students/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/students/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/students/lifecycle/**").hasRole("ADMIN")

                        // FINANCE is read-only: it may view students and attendance (GET) but
                        // never records attendance or adds/changes students.
                        .requestMatchers(HttpMethod.GET, "/api/v1/students/**")
                        .hasAnyRole("ADMIN", "TRAINER", "FINANCE")

                        // Attendance rules MUST come before the broad "/api/v1/programs/**" ADMIN rule,
                        // otherwise first-match wins and TRAINER is wrongly blocked (403) here.
                        .requestMatchers(HttpMethod.PUT, "/api/v1/programs/*/cohorts/*/attendance/**")
                        .hasAnyRole("ADMIN", "TRAINER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/programs/*/cohorts/*/attendance/**")
                        .hasAnyRole("ADMIN", "TRAINER", "FINANCE")
                        .requestMatchers(HttpMethod.GET, "/api/v1/attendance/**")
                        .hasAnyRole("ADMIN", "TRAINER", "FINANCE")
                        .requestMatchers("/api/v1/attendance/**").hasAnyRole("ADMIN", "TRAINER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/programs/*/attendance", "/api/v1/programs/*/participants")
                        .hasAnyRole("ADMIN", "TRAINER", "FINANCE")

                        // FINANCE browses programs to reach cohort attendance; TRAINER to pick the
                        // program and cohort for attendance and for adding students.
                        .requestMatchers(HttpMethod.GET, "/api/v1/programs", "/api/v1/programs/*")
                        .hasAnyRole("ADMIN", "TRAINER", "FINANCE")
                        .requestMatchers("/api/v1/programs/**").hasRole("ADMIN")

                        // Every role manages its own bio/profile picture; must precede the
                        // ADMIN-only "/users/**" rule below (first match wins).
                        .requestMatchers("/api/v1/users/me", "/api/v1/users/me/**").authenticated()
                        .requestMatchers("/api/v1/users/**").hasRole("ADMIN")

                        .anyRequest().authenticated()
                )

                .authenticationProvider(authenticationProvider)
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)

                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(authEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler)
                );

        return http.build();
    }

    /**
     * Browser origins allowed to call the API ({@code APP_CORS_ALLOWED_ORIGINS}, comma-separated).
     * Credentials are allowed so the HttpOnly refresh cookie reaches /api/v1/auth/refresh and
     * /logout. With no origins configured no mapping is registered (cross-origin calls refused).
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${app.security.cors.allowed-origins:}") String[] allowedOrigins) {
        List<String> origins = Arrays.stream(allowedOrigins)
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toList();
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        if (!origins.isEmpty()) {
            CorsConfiguration config = new CorsConfiguration();
            config.setAllowedOrigins(origins);
            config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
            config.setAllowedHeaders(List.of("Authorization", "Content-Type", "If-Match"));
            config.setExposedHeaders(List.of("ETag"));
            config.setAllowCredentials(true);
            config.setMaxAge(3600L);
            source.registerCorsConfiguration("/api/**", config);
        }
        return source;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationProvider authenticationProvider(
            UserDetailsService userDetailsService,
            PasswordEncoder passwordEncoder
    ) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return provider;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

}
