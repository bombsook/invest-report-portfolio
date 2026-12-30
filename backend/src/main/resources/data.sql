INSERT INTO users VALUES (1,'고객 A','CUSTOMER'),(2,'고객 B','CUSTOMER'),(3,'고객 C','CUSTOMER'),(4,'관리자','ADMIN') ON CONFLICT DO NOTHING;
INSERT INTO users VALUES (5,'고객 D','CUSTOMER'),(6,'고객 E','CUSTOMER') ON CONFLICT DO NOTHING;
INSERT INTO investor_profiles VALUES
 (1,'안정형',10,55,5,5,25),(2,'안정추구형',25,45,10,5,15),
 (3,'위험중립형',45,30,10,10,5),(5,'적극투자형',65,15,10,5,5),
 (6,'공격투자형',85,5,5,5,0) ON CONFLICT DO NOTHING;
INSERT INTO etf_master VALUES
 ('SPY','미국 S&P 500','주식',true,'1993-02'),
 ('QQQ','나스닥 100','주식',true,'1999-04'),
 ('IWM','미국 중소형주','주식',true,'2000-06'),
 ('SCHD','미국 배당주','주식',true,'2011-11'),
 ('VEA','미국 외 선진국','주식',true,'2007-08'),
 ('VWO','신흥국','주식',true,'2005-04'),
 ('EWY','한국 주식','주식',true,'2000-06'),
 ('BND','미국 종합채권','채권',true,'2007-05'),
 ('TLT','미국 장기 국채','채권',true,'2002-08'),
 ('SHY','미국 단기 국채','채권',true,'2002-08'),
 ('LQD','미국 투자등급 회사채','채권',true,'2002-08'),
 ('GLD','금','원자재',true,'2004-12'),
 ('DBC','종합 원자재','원자재',true,'2006-03'),
 ('VNQ','미국 리츠','부동산',true,'2004-10'),
 ('SGOV','미국 초단기 국채','현금성',true,'2020-07')
 ON CONFLICT DO NOTHING;
