package com.skouna.reservator.config;

import com.skouna.reservator.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

import java.io.IOException;
import java.util.UUID;

@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain filterChain(
            HttpSecurity http,
            ObjectProvider<JwtDecoder> jwtDecoderProvider) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/v1/**").authenticated()
                        .anyRequest().permitAll())
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(this::writeUnauthenticatedProblem));
        var jwtDecoder = jwtDecoderProvider.getIfAvailable();
        if (jwtDecoder != null) {
            http.oauth2ResourceServer(resourceServer -> resourceServer
                    .authenticationEntryPoint(this::writeUnauthenticatedProblem)
                    .jwt(jwt -> jwt.decoder(jwtDecoder)));
        }
        return http.build();
    }

    private void writeUnauthenticatedProblem(
            HttpServletRequest request,
            HttpServletResponse response,
            Exception exception) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        var instance = request.getRequestURI()
                .replace("\\", "\\\\")
                .replace("\"", "\\\"");
        var traceId = UUID.randomUUID().toString();
        response.getWriter().write("""
                {
                  "type": "https://reservator.example/problems/unauthenticated",
                  "title": "Unauthenticated",
                  "status": 401,
                  "detail": "Authentication is required.",
                  "instance": "%s",
                  "code": "%s",
                  "traceId": "%s"
                }
                """.formatted(
                instance,
                ErrorCode.UNAUTHENTICATED.name(),
                traceId));
    }
}
