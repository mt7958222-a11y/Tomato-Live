package com.tomato.live.order;
import com.tomato.live.common.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.MessageDigest;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/orders")
public class OrderController {
  private final JdbcClient db;
  OrderController(JdbcClient db) { this.db = db; }
  record Item(@NotBlank String name, @Min(1) @Max(100) int quantity, @Min(1) @Max(10_000_000) long unitPrice) {}
  record NewOrder(@NotNull Long restaurantId, @NotEmpty @Size(max = 50) List<@NotNull @Valid Item> items) {}
  record Change(@NotNull OrderStatus status) {}

  @PostMapping @ResponseStatus(HttpStatus.CREATED) @Transactional
  public Map<String, Object> create(@AuthenticationPrincipal Jwt jwt, @RequestHeader("Idempotency-Key") String key,
      @Valid @RequestBody NewOrder o) throws Exception {
    if (!role(jwt).equals("CUSTOMER")) throw new ApiException(HttpStatus.FORBIDDEN, "Customers only");
    if (key.isBlank() || key.length() > 200) throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid Idempotency-Key");
    if (db.sql("select count(*) from restaurants where id=?").param(o.restaurantId()).query(Long.class).single() == 0)
      throw new ApiException(HttpStatus.BAD_REQUEST, "Unknown restaurant");
    String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(o.toString().getBytes()));
    long total = o.items().stream().mapToLong(i -> i.quantity() * i.unitPrice()).sum();
    var id = db.sql("insert into orders(customer_id,restaurant_id,total,idempotency_key,request_hash) values(?,?,?,?,?) "
        + "on conflict (customer_id,idempotency_key) do nothing returning id")
      .params(user(jwt), o.restaurantId(), total, key, hash).query(Long.class).optional();
    if (id.isPresent()) {
      for (Item i : o.items())
        db.sql("insert into order_items values(?,?,?,?)").params(id.get(), i.name(), i.quantity(), i.unitPrice()).update();
      return view(id.get());
    }
    var old = db.sql("select id, request_hash from orders where customer_id=? and idempotency_key=?")
      .params(user(jwt), key).query().singleRow();
    if (!hash.equals(old.get("request_hash")))
      throw new ApiException(HttpStatus.CONFLICT, "Idempotency-Key reused with a different body");
    return view((Long) old.get("id"));
  }

  @GetMapping
  public List<Map<String, Object>> list(@AuthenticationPrincipal Jwt jwt) {
    String where = switch (role(jwt)) { case "CUSTOMER" -> "customer_id=?"; case "RESTAURANT" -> "restaurant_id=?";
      case "RIDER" -> "rider_id=?"; case "ADMIN" -> "? is not null"; default -> "false and ?=0"; };
    return db.sql("select id, status, total, paid from orders where " + where + " order by id desc limit 50")
      .param(user(jwt)).query().listOfRows();
  }

  @GetMapping("/{id}")
  public Map<String, Object> get(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
    authorize(jwt, id, "");
    return view(id);
  }

  @PostMapping("/{id}/status") @Transactional
  public Map<String, Object> status(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @Valid @RequestBody Change c) {
    var o = authorize(jwt, id, " for update");
    var from = OrderStatus.valueOf((String) o.get("status"));
    if (!from.allows(c.status(), role(jwt)))
      throw new ApiException(HttpStatus.CONFLICT, "Illegal transition " + from + " -> " + c.status());
    if (c.status() == OrderStatus.ACCEPTED && !(Boolean) o.get("paid"))
      throw new ApiException(HttpStatus.CONFLICT, "Payment has not succeeded");
    db.sql("update orders set status=? where id=?").params(c.status().name(), id).update();
    if (o.get("rider_id") != null && (c.status() == OrderStatus.DELIVERED || c.status() == OrderStatus.CANCELLED))
      db.sql("update riders set active_load=active_load-1 where id=?").param(o.get("rider_id")).update();
    return view(id);
  }

  private Map<String, Object> authorize(Jwt jwt, long id, String lock) {
    var rows = db.sql("select * from orders where id=?" + lock).param(id).query().listOfRows();
    String column = switch (role(jwt)) { case "CUSTOMER" -> "customer_id"; case "RESTAURANT" -> "restaurant_id";
      case "RIDER" -> "rider_id"; default -> null; };
    if (rows.isEmpty() || (column != null && !Long.valueOf(user(jwt)).equals(rows.get(0).get(column))))
      throw new ApiException(HttpStatus.NOT_FOUND, "Order not found");
    return rows.get(0);
  }
  private Map<String, Object> view(long id) {
    return db.sql("select id, status, total, restaurant_id, rider_id, paid from orders where id=?").param(id).query().singleRow();
  }
  private static long user(Jwt j) { return Long.parseLong(j.getSubject()); }
  private static String role(Jwt j) { return j.getClaimAsString("role"); }
}
