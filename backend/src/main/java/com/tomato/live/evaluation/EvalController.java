
package com.tomato.live.evaluation;

import com.tomato.live.auth.AuthController;
import com.tomato.live.common.ApiException;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.*;
import java.util.stream.IntStream;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(name = "app.eval-enabled", havingValue = "true")
public class EvalController {

    private final AuthController auth;
    private final BCryptPasswordEncoder passwords;
    private final JdbcClient db;

    EvalController(
            AuthController auth,
            BCryptPasswordEncoder passwords,
            JdbcClient db
    ) {
        this.auth = auth;
        this.passwords = passwords;
        this.db = db;
    }

    record Point(double lat, double lng) {}

    record Actors(
            @Min(0) @Max(1000) int riders,
            @Min(0) @Max(1000) int restaurants,
            @Min(0) @Max(1000) int customers,
            @NotNull Point near,
            @Min(1) int riderCapacity
    ) {}

    @PostMapping("/api/eval/actors")
    @Transactional
    public Map<String, Object> actors(
            @Valid @RequestBody Actors a
    ) {
        return Map.of(
                "riders", make(a.riders(), "RIDER", a),
                "restaurants", make(a.restaurants(), "RESTAURANT", a),
                "customers", make(a.customers(), "CUSTOMER", a)
        );
    }

    // Temporary local evaluation-account password repair.
    @PostMapping("/api/eval/actors/{id}/repair-password")
    @Transactional
    public Map<String, Object> repairPassword(
            @PathVariable long id
    ) {
        int updated = db.sql("""
                UPDATE users
                SET password_hash = ?
                WHERE id = ?
                  AND role = 'RIDER'
                """)
                .params(passwords.encode("!"), id)
                .update();

        if (updated == 0) {
            throw new ApiException(
                    HttpStatus.NOT_FOUND,
                    "Rider not found"
            );
        }

        return Map.of(
                "success", true,
                "rider_id", id,
                "message", "Rider password repaired"
        );
    }

    private List<Map<String, Object>> make(
            int n,
            String role,
            Actors a
    ) {
        return IntStream.range(0, n)
                .mapToObj(i -> {
                    long id = auth.createUser(
                            role,
                            UUID.randomUUID() + "@eval.local",
                            passwords.encode("!"),
                            role
                    );

                    Map<String, Object> out = new LinkedHashMap<>(
                            Map.of(
                                    "id", id,
                                    "token", auth.token(id, role)
                            )
                    );

                    if (role.equals("RIDER")) {
                        auth.createRider(id, a.riderCapacity());
                        out.put("capacity", a.riderCapacity());
                    }

                    if (role.equals("RESTAURANT")) {
                        auth.createRestaurant(
                                id,
                                a.near().lat(),
                                a.near().lng()
                        );
                    }

                    return out;
                })
                .toList();
    }
}