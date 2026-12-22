package com.tomato.live.auth;
import com.tomato.live.common.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/auth")
public class AuthController {
  private final JdbcClient db; private final JwtEncoder jwt; private final BCryptPasswordEncoder passwords;
  AuthController(JdbcClient db, JwtEncoder jwt, BCryptPasswordEncoder passwords) { this.db = db; this.jwt = jwt; this.passwords = passwords; }
  record Register(@NotBlank String name, @NotBlank @Email String email, @Size(min = 8, max = 72) @NotNull String password,
      @NotNull @Pattern(regexp = "CUSTOMER|RESTAURANT|RIDER") String role,
      @DecimalMin("-90") @DecimalMax("90") Double lat, @DecimalMin("-180") @DecimalMax("180") Double lng) {}
  record Login(@NotBlank String email, @NotBlank String password) {}

  @PostMapping("/register") @ResponseStatus(HttpStatus.CREATED) @Transactional
  public Map<String, Object> register(@Valid @RequestBody Register r) {
    if (r.role().equals("RESTAURANT") && (r.lat() == null || r.lng() == null))
      throw new ApiException(HttpStatus.BAD_REQUEST, "lat and lng are required");
    try {
      long id = createUser(r.name(), r.email(), passwords.encode(r.password()), r.role());
      if (r.role().equals("RESTAURANT")) createRestaurant(id, r.lat(), r.lng());
      if (r.role().equals("RIDER")) createRider(id, 2);
      return Map.of("id", id, "token", token(id, r.role()));
    } catch (DuplicateKeyException e) { throw new ApiException(HttpStatus.CONFLICT, "Email already registered"); }
  }
  @PostMapping("/login")
  public Map<String, Object> login(@Valid @RequestBody Login l) {
    var u = db.sql("select id, role, password_hash from users where email=?").param(l.email()).query().listOfRows();
    if (u.isEmpty() || !passwords.matches(l.password(), (String) u.get(0).get("password_hash")))
      throw new ApiException(HttpStatus.UNAUTHORIZED, "Wrong email or password");
    long id = (Long) u.get(0).get("id");
    return Map.of("id", id, "token", token(id, (String) u.get(0).get("role")));
  }
  public long createUser(String name, String email, String hash, String role) {
    return db.sql("insert into users(name,email,password_hash,role) values(?,?,?,?) returning id")
      .params(name, email, hash, role).query(Long.class).single();
  }
  public void createRestaurant(long id, double lat, double lng) { db.sql("insert into restaurants values(?,?,?)").params(id, lat, lng).update(); }
  public void createRider(long id, int capacity) { db.sql("insert into riders(id,capacity) values(?,?)").params(id, capacity).update(); }
  public String token(long id, String role) {
    var claims = JwtClaimsSet.builder().subject(Long.toString(id)).claim("role", role)
      .expiresAt(Instant.now().plusSeconds(86400)).build();
    return jwt.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
  }
  @Bean ApplicationRunner admin(@Value("${app.admin-email}") String email, @Value("${app.admin-password}") String password) {
    return args -> {
      if (!email.isBlank() && !password.isBlank())
        db.sql("insert into users(name,email,password_hash,role) values('Admin',?,?,'ADMIN') on conflict do nothing")
          .params(email, passwords.encode(password)).update();
    };
  }
}
