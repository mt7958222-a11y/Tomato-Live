package com.tomato.live.admin;
import com.tomato.live.common.ApiException;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/admin")
public class AdminController {
 private final JdbcClient db;
 public AdminController(JdbcClient db){this.db=db;}
 @GetMapping("/dashboard") public Map<String,Object> dashboard(@AuthenticationPrincipal Jwt jwt){
  requireAdmin(jwt);
  Map<String,Object> counts=db.sql("""
   SELECT COUNT(*) total_orders,
     COUNT(*) FILTER (WHERE status='DELIVERED') completed_orders,
     COUNT(*) FILTER (WHERE status NOT IN ('DELIVERED','CANCELLED')) open_orders,
     COALESCE(SUM(total) FILTER (WHERE status='DELIVERED'),0) revenue_paise,
     (SELECT COUNT(*) FROM riders) total_riders,
     (SELECT COUNT(*) FROM users WHERE role='CUSTOMER') total_customers,
     (SELECT COUNT(*) FROM restaurants) total_restaurants
   FROM orders
   """).query().singleRow();
  List<Map<String,Object>> recent=db.sql("SELECT id,status,total,paid,rider_id,created_at FROM orders ORDER BY id DESC LIMIT 10").query().listOfRows();
  return Map.of("summary",counts,"recent_orders",recent);
 }
 @GetMapping("/rider-performance") public List<Map<String,Object>> riderPerformance(@AuthenticationPrincipal Jwt jwt){
  requireAdmin(jwt);
  return db.sql("""
   SELECT r.id rider_id, u.name rider_name, r.capacity, r.active_load,
     COUNT(o.id) FILTER (WHERE o.status='DELIVERED') completed_deliveries,
     ROUND(AVG(EXTRACT(EPOCH FROM (o.delivered_at-o.created_at))/60)
       FILTER (WHERE o.delivered_at IS NOT NULL), 1) average_delivery_minutes
   FROM riders r JOIN users u ON u.id=r.id
   LEFT JOIN orders o ON o.rider_id=r.id
   GROUP BY r.id,u.name,r.capacity,r.active_load
   ORDER BY completed_deliveries DESC,r.id
   """).query().listOfRows();
 }
 private void requireAdmin(Jwt jwt){if(jwt==null||!"ADMIN".equals(jwt.getClaimAsString("role")))throw new ApiException(HttpStatus.FORBIDDEN,"Admins only");}
}
