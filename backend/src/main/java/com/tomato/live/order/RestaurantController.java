package com.tomato.live.order;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;
@RestController
public class RestaurantController {
  private final JdbcClient db;
  RestaurantController(JdbcClient db) { this.db = db; }
  @GetMapping("/api/restaurants")
  public List<Map<String, Object>> list() {
    return db.sql("select r.id, u.name from restaurants r join users u on u.id=r.id order by r.id desc limit 100").query().listOfRows();
  }
}
