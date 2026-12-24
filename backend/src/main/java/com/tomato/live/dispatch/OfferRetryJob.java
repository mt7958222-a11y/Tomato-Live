package com.tomato.live.dispatch;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
public class OfferRetryJob {
    private final JdbcClient db;
    private final DispatchService dispatch;

    public OfferRetryJob(JdbcClient db, DispatchService dispatch) {
        this.db = db;
        this.dispatch = dispatch;
    }

    @Scheduled(fixedDelay = 10_000)
    public void retryUnassigned() {
        db.sql("""
                select id from orders o
                where status = 'READY' and rider_id is null
                  and not exists (select 1 from delivery_offers d
                      where d.order_id = o.id and d.status = 'PENDING' and d.expires_at > now())
                order by random() limit 20
                """)
          .query(Long.class).list()
          .forEach(dispatch::dispatchOrder);
    }
}