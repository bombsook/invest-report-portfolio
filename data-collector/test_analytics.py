from datetime import date, timedelta
from statistics import stdev
import unittest

from analytics import analyze, month_id, persistence
from mock_broker import positions


class StatisticsTests(unittest.TestCase):
    def test_daily_returns_and_matched_dates(self):
        days = [date(2025, 3, 3) + timedelta(days=i) for i in range(5)]
        series = dict(zip(days, [100, 110, 99, 99, 108.9]))
        data = {"SPY": series, "ETF": dict(series), "FLAT": dict.fromkeys(days,100)}
        del data["ETF"][days[1]]
        result = analyze(data, month_id(days[-1]))
        spy = result["rows"][0]
        self.assertEqual(spy["daily"], round(100*stdev([0,.1]),3))
        self.assertEqual(spy["annual"], round(100*stdev([0,.1])*(252**.5),2))
        self.assertEqual(spy["pairs"][1], {"r": 1.0, "n": 2})
        self.assertIsNone(spy["pairs"][2]["r"])

    def test_all_symbols_share_identical_end_and_sample(self):
        days = [date(2025,3,3)+timedelta(days=i) for i in range(5)]
        prices = dict(zip(days,[100,101,103,104,105]))
        data = {str(i):dict(prices) for i in range(14)}
        data["SPY"] = dict(prices)
        data["SPY"][days[-1]] = None
        del data["8"][days[0]]
        result = analyze(data, month_id(days[-1]))
        self.assertEqual((result["start"],result["end"]),("2025-03-04","2025-03-06"))
        self.assertEqual(result["excluded"],2)
        self.assertEqual(result["missing"][-1]["symbols"],["SPY"])
        self.assertEqual({r["n"] for r in result["rows"]},{2})
        self.assertEqual({p["n"] for r in result["rows"] for p in r["pairs"]},{2})
        data["4"][days[2]] = 0
        self.assertEqual(analyze(data,month_id(days[-1]))["error"],"insufficient")

    def test_no_substitution_for_missing_month_end(self):
        dates = [date(2025,m,t) for m in range(1,5) for t in (20,21)]
        data = {s:dict(zip(dates,range(100,108))) for s in ["SPY","BND"]}
        del data["BND"][dates[3]]
        result = analyze(data,month_id(dates[-1]))
        self.assertTrue(all(r["periods"]["1"]["samples"]==0 for r in result["rows"]))

    def test_incomplete_month_and_lookahead(self):
        prices = {date(2025,i+1,20):v for i,v in enumerate([10,12,13,11,14,15])}
        ends = {month_id(d):d for d in prices if d.month<=5}
        self.assertEqual(persistence(prices,ends,1), {"wins":1,"samples":2,"rate":50.0})
        self.assertIsNone(persistence(prices,ends,12)["rate"])
        del ends[month_id(date(2025,3,20))]
        self.assertEqual(persistence(prices,ends,1)["samples"], 0)

    def test_budget_and_inactive_fund(self):
        assets = {"SPY":"stocks","QQQ":"stocks","BND":"bonds"}
        profiles = [{"id":1,"targets":{"stocks":10,"bonds":90}}]
        quotes = [dict(day="2026-11-30", symbol=s, price=100) for s in assets]
        self.assertEqual(positions(quotes,assets,profiles)["1"],{"SPY":50,"QQQ":50,"BND":900})
        del assets["QQQ"]
        self.assertEqual(positions(quotes,assets,profiles)["1"],{"SPY":100,"BND":900})
