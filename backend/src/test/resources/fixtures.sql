-- Seed a fresh demo only. Do not restore missing prices at every restart.
WITH seeded AS (
 INSERT INTO users VALUES (1,'고객 A','CUSTOMER'),(2,'고객 B','CUSTOMER'),(3,'고객 C','CUSTOMER'),(4,'관리자','ADMIN')
 ON CONFLICT DO NOTHING RETURNING id
), positions AS (
 INSERT INTO holdings SELECT id,symbol,qty FROM seeded JOIN
 (VALUES (1,'SPY',5),(1,'BND',3),(1,'GLD',2),(2,'SPY',10),(3,'SPY',1),(3,'GLD',9))
 AS h(cid,symbol,qty) ON h.cid=seeded.id
), quotes AS (
 INSERT INTO prices SELECT symbol,d::date,p,'sample' FROM
 (VALUES ('SPY','2026-10-30',100),('SPY','2026-11-30',110),
 ('BND','2026-10-30',100),('BND','2026-11-30',102),
 ('GLD','2026-10-30',100),('GLD','2026-11-30',95)) AS q(symbol,d,p)
 WHERE EXISTS (SELECT 1 FROM seeded WHERE id=1) ON CONFLICT DO NOTHING RETURNING symbol
)
INSERT INTO collection_runs(source,status) SELECT 'sample','SEEDED' WHERE EXISTS (SELECT 1 FROM quotes);
