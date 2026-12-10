INSERT INTO orders (id, customer_code, status, total_cents, created_at)
SELECT
    g,
    'CUST-' || (g % 50),
    CASE WHEN g % 5 = 0 THEN 'CANCELLED' ELSE 'PAID' END,
    (1000 + (g * 37) % 90000),
    NOW() - ((g % 90) || ' days')::interval
FROM generate_series(1, 500) AS g;

SELECT setval(pg_get_serial_sequence('orders', 'id'), (SELECT MAX(id) FROM orders));

INSERT INTO order_events (order_id, event_type, payload, created_at)
SELECT
    o.id,
    CASE WHEN e % 3 = 0 THEN 'SHIPPED' WHEN e % 3 = 1 THEN 'NOTE' ELSE 'AUDIT' END,
    repeat('x', 200) || '-event-' || e,
    NOW() - ((e % 30) || ' days')::interval
FROM orders o
CROSS JOIN generate_series(1, 40) AS e;
