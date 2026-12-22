package com.tomato.live.auth;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.tomato.live.common.Errors;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
@Configuration
public class SecurityConfig {
  @Bean SecretKeySpec key(@Value("${app.jwt-secret}") String s) { return new SecretKeySpec(s.getBytes(), "HmacSHA256"); }
  @Bean JwtEncoder encoder(SecretKeySpec k) { return new NimbusJwtEncoder(new ImmutableSecret<>(k)); }
  @Bean JwtDecoder decoder(SecretKeySpec k) { return NimbusJwtDecoder.withSecretKey(k).build(); }
  @Bean BCryptPasswordEncoder passwords() { return new BCryptPasswordEncoder(); }
  @Bean SecurityFilterChain chain(HttpSecurity http, ObjectMapper json) throws Exception {
    AuthenticationEntryPoint unauthorized = (req, res, e) -> {
      res.setStatus(401); res.setContentType("application/json");
      json.writeValue(res.getOutputStream(), Errors.body(HttpStatus.UNAUTHORIZED, "Missing or invalid token"));
    };
    return http.csrf(c -> c.disable())
      .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
      .authorizeHttpRequests(a -> a.requestMatchers("/api/auth/**", "/api/eval/**", "/api/payments/webhook",
          "/docs/**", "/swagger-ui/**", "/v3/api-docs/**", "/error").permitAll().anyRequest().authenticated())
      .oauth2ResourceServer(o -> o.jwt(j -> {}).authenticationEntryPoint(unauthorized))
      .build();
  }
}
