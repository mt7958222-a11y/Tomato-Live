package com.tomato.live.notifications;
import com.tomato.live.common.ApiException;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/notifications")
public class NotificationController {
 private final JdbcClient db;
 public NotificationController(JdbcClient db){this.db=db;}
 @GetMapping public Map<String,Object> list(@AuthenticationPrincipal Jwt jwt){long uid=userId(jwt);List<Map<String,Object>> items=db.sql("SELECT id,order_id,event_type,message,created_at,read_at FROM notifications WHERE user_id=? ORDER BY id DESC LIMIT 30").param(uid).query().listOfRows();long unread=db.sql("SELECT COUNT(*) FROM notifications WHERE user_id=? AND read_at IS NULL").param(uid).query(Long.class).single();return Map.of("items",items,"unread_count",unread);}
 @PostMapping("/{id}/read") public Map<String,Object> markRead(@AuthenticationPrincipal Jwt jwt,@PathVariable long id){int n=db.sql("UPDATE notifications SET read_at=NOW() WHERE id=? AND user_id=? AND read_at IS NULL").params(id,userId(jwt)).update();if(n==0)throw new ApiException(HttpStatus.NOT_FOUND,"Unread notification not found");return Map.of("success",true);}
 @PostMapping("/read-all") public Map<String,Object> markAllRead(@AuthenticationPrincipal Jwt jwt){int n=db.sql("UPDATE notifications SET read_at=NOW() WHERE user_id=? AND read_at IS NULL").param(userId(jwt)).update();return Map.of("success",true,"updated",n);}
 private long userId(Jwt jwt){if(jwt==null)throw new ApiException(HttpStatus.UNAUTHORIZED,"Authentication required");try{return Long.parseLong(jwt.getSubject());}catch(NumberFormatException e){throw new ApiException(HttpStatus.UNAUTHORIZED,"Invalid user identity");}}
}
