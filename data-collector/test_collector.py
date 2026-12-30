import unittest
from datetime import date, datetime, timezone
from collector import select, series

SYMBOLS = ("SPY","BND","GLD")


class CloseTests(unittest.TestCase):
    def test_month_end_weekend_and_incomplete_symbol(self):
        first = date(2024, 12, 1)
        bars = {s: {date(2024, 11, 29): 100, date(2024, 12, 2): 101} for s in SYMBOLS}
        self.assertEqual(len(select(bars, first)), 6)
        del bars["GLD"][date(2024, 12, 2)]
        with self.assertRaises(KeyError):
            select(bars, first)

    def test_current_bar_is_excluded_until_cutoff(self):
        close = int(datetime(2024, 12, 2, 21, tzinfo=timezone.utc).timestamp())
        data = {"meta": {"symbol": "SPY", "currency": "USD", "regularMarketTime": close,
                         "regularMarketPrice": 101, "currentTradingPeriod":{"regular":{"end":close}}},
                "timestamp": [close - 23400], "indicators": {"quote": [{"close": [None]}]}}
        self.assertEqual(series(data, "SPY", date(2024, 12, 1)), {})
        self.assertEqual(series(data, "SPY", date(2024, 12, 2))[date(2024, 12, 2)], 101)
        data["meta"]["regularMarketTime"] = close - 3600
        self.assertIsNone(series(data, "SPY", date(2024, 12, 2))[date(2024, 12, 2)])
