create table users(id bigint generated always as identity primary key, name text not null,
  email text not null unique, password_hash text not null,
  role text not null check(role in ('CUSTOMER','RESTAURANT','RIDER','ADMIN')));
create table restaurants(id bigint primary key references users, lat double precision not null, lng double precision not null);
create table riders(id bigint primary key references users, capacity int not null check(capacity>0),
  active_load int not null default 0, check(active_load between 0 and capacity));
create table orders(id bigint generated always as identity primary key,
  customer_id bigint not null references users, restaurant_id bigint not null references restaurants,
  rider_id bigint references riders, status text not null default 'PLACED', total bigint not null,
  paid boolean not null default false, idempotency_key text not null, request_hash text not null,
  unique(customer_id, idempotency_key));
create table order_items(order_id bigint not null references orders, item_name text not null,
  quantity int not null, unit_price bigint not null);
create table webhook_events(event_id text primary key, processed_at timestamptz not null default now());
