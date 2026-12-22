package com.tomato.live.payment;
import com.fasterxml.jackson.databind.*;
import com.tomato.live.common.ApiException;
import java.io.IOException;
import java.security.*;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
@RestController
public class WebhookController {
  private static final Pattern SIGNATURE = Pattern.compile("t=(\\d{1,12}),v1=([0-9a-f]{64})");
  private final JdbcClient db; private final ObjectMapper json; private final byte[] secret;
  WebhookController(JdbcClient db, ObjectMapper json, @Value("${app.webhook-secret}") String secret) {
    this.db = db; this.json = json; this.secret = secret.getBytes();
  }
  @PostMapping("/api/payments/webhook") @Transactional
  public Map<String, Object> receive(@RequestHeader("X-Signature") String header, @RequestBody byte[] raw)
      throws IOException, GeneralSecurityException {
    var m = SIGNATURE.matcher(header);
    if (!m.matches()) throw bad("Invalid signature");
    Mac mac = Mac.getInstance("HmacSHA256");
    mac.init(new SecretKeySpec(secret, "HmacSHA256"));
    mac.update((m.group(1) + ".").getBytes());
    if (!MessageDigest.isEqual(mac.doFinal(raw), HexFormat.of().parseHex(m.group(2)))) throw bad("Invalid signature");
    if (Math.abs(Instant.now().getEpochSecond() - Long.parseLong(m.group(1))) > 300) throw bad("Stale timestamp");
    JsonNode e = json.readTree(raw);
    if (e.path("id").asText().isBlank() || !e.path("type").asText().equals("payment.succeeded")) throw bad("Unsupported event");
    if (db.sql("insert into webhook_events(event_id) values(?) on conflict do nothing").param(e.path("id").asText()).update() == 0)
      return Map.of("received", true, "duplicate", true);
    var total = db.sql("select total from orders where id=? for update").param(e.at("/data/order_id").asLong())
      .query(Long.class).optional().orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order not found"));
    if (e.at("/data/amount").decimalValue().compareTo(java.math.BigDecimal.valueOf(total)) != 0) throw bad("Amount mismatch");
    db.sql("update orders set paid=true where id=?").param(e.at("/data/order_id").asLong()).update();
    return Map.of("received", true, "duplicate", false);
  }
  private static ApiException bad(String message) { return new ApiException(HttpStatus.BAD_REQUEST, message); }
}
