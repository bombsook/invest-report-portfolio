CREATE SCHEMA IF NOT EXISTS invest_live;
CREATE TABLE IF NOT EXISTS users (
 id integer PRIMARY KEY, name text NOT NULL, role text NOT NULL CHECK (role IN ('CUSTOMER','ADMIN'))
);
CREATE TABLE IF NOT EXISTS holdings (
 customer_id integer REFERENCES users(id), symbol text, shares integer NOT NULL CHECK(shares>=0),
 PRIMARY KEY(customer_id,symbol)
);
CREATE TABLE IF NOT EXISTS prices (
 symbol text, price_date date, price numeric NOT NULL CHECK(price>0), source text NOT NULL,
 PRIMARY KEY(symbol,price_date)
);
CREATE TABLE IF NOT EXISTS reports (
 customer_id integer REFERENCES users(id), month text, status text NOT NULL,
 content text NOT NULL, updated_at timestamptz NOT NULL DEFAULT now(),
 PRIMARY KEY(customer_id,month)
);
CREATE TABLE IF NOT EXISTS audit_logs (
 id bigserial PRIMARY KEY, event text NOT NULL, customer_id integer REFERENCES users(id),
 created_at timestamptz DEFAULT now()
);
CREATE TABLE IF NOT EXISTS collection_runs (
 id bigserial PRIMARY KEY, source text NOT NULL, status text NOT NULL, created_at timestamptz DEFAULT now()
);

-- Previously all snapshots and events belonged to November 2026.
ALTER TABLE collection_runs ADD COLUMN IF NOT EXISTS month text DEFAULT '2026-11';
ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS month text DEFAULT '2026-11';
CREATE TABLE IF NOT EXISTS market_periods (
 month text PRIMARY KEY, opening date NOT NULL, closing date NOT NULL,
 collected_at timestamptz NOT NULL, CHECK (opening < closing)
);
INSERT INTO market_periods
 SELECT '2026-11', DATE '2026-10-30', DATE '2026-11-30', max(created_at)
 FROM collection_runs WHERE month='2026-11' AND status='SUCCESS'
 HAVING count(*)>0 AND (SELECT count(*) FROM prices WHERE price_date IN ('2026-10-30','2026-11-30'))=6
 ON CONFLICT DO NOTHING;

CREATE TABLE IF NOT EXISTS etf_master (
 symbol varchar(12) PRIMARY KEY, name varchar(80) NOT NULL,
 category text NOT NULL CHECK(category IN ('주식','채권','원자재','부동산','현금성')),
 active boolean NOT NULL, first_month text NOT NULL,
 CHECK(symbol <> 'SPY' OR (active AND category='주식'))
);
CREATE TABLE IF NOT EXISTS investor_profiles (
 customer_id integer PRIMARY KEY REFERENCES users(id), label text NOT NULL,
 equity int NOT NULL, bonds int NOT NULL, commodities int NOT NULL,
 property int NOT NULL, cash int NOT NULL,
 CHECK(equity+bonds+commodities+property+cash=100)
);
CREATE TABLE IF NOT EXISTS monthly_holdings (
 month text NOT NULL, customer_id integer REFERENCES users(id), symbol text NOT NULL,
 shares integer NOT NULL CHECK(shares>0), PRIMARY KEY(month,customer_id,symbol)
);
ALTER TABLE market_periods ADD COLUMN IF NOT EXISTS universe text;

CREATE TABLE IF NOT EXISTS ops_events (
 id bigserial PRIMARY KEY, at_time timestamptz NOT NULL DEFAULT clock_timestamp(),
 actor text NOT NULL, action text NOT NULL, target text NOT NULL,
 before_state text, after_state text
);
CREATE INDEX IF NOT EXISTS ops_time ON ops_events(at_time DESC);
CREATE TABLE IF NOT EXISTS market_jobs (
 job_key text PRIMARY KEY, started timestamptz NOT NULL DEFAULT now(), completed boolean NOT NULL DEFAULT false
);
