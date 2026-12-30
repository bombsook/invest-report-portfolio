"""Monthly USD closes. Trading dates are the dates of US daytime bars in UTC."""
import calendar
import time
import math
from urllib.error import HTTPError, URLError
import json
import sys
from datetime import date, datetime, timedelta, timezone
from urllib.request import Request, urlopen
from concurrent.futures import ThreadPoolExecutor
from mock_broker import positions



def day(ts):
    return datetime.fromtimestamp(ts, timezone.utc).date()

def series(data, symbol, cutoff):
    meta = data["meta"]
    if meta["symbol"] != symbol or meta["currency"] != "USD":
        raise ValueError("instrument")
    prices = {day(t): v for t, v in zip(data["timestamp"], data["indicators"]["quote"][0]["close"])
              if day(t) <= cutoff}
    # Yahoo sometimes publishes the regular-session close before populating the daily bar.
    stamp = meta.get("regularMarketTime")
    regular = meta.get("currentTradingPeriod", {}).get("regular", {})
    end = regular.get("end")
    closed = stamp and (stamp >= end if end and day(end) == day(stamp)
                        else datetime.fromtimestamp(stamp, timezone.utc).hour >= 20)
    if closed and day(stamp) <= cutoff and prices.get(day(stamp)) is None:
        prices[day(stamp)] = meta.get("regularMarketPrice")
    return prices

def fetch(symbol, start, cutoff):
    epoch = lambda d: calendar.timegm(d.timetuple())
    url = (f"https://query1.finance.yahoo.com/v8/finance/chart/{symbol}?interval=1d"
           f"&period1={epoch(start)}&period2={epoch(cutoff + timedelta(days=1))}")
    with urlopen(Request(url, headers={"User-Agent":"Mozilla/5.0"}),timeout=10) as response:
        data = json.load(response)["chart"]["result"][0]
    if data["meta"]["instrumentType"] != "ETF":
        raise ValueError("ETF required")
    return series(data, symbol, cutoff)

def select(data, first):
    days = set().union(*(values.keys() for values in data.values()))
    opening = max(d for d in days if d < first)
    closing = max(d for d in days if d >= first)
    return [dict(symbol=s, day=d.isoformat(), price=round(data[s][d], 2))
            for s in data for d in (opening, closing)]

def first_month(symbol):
    url = f"https://query1.finance.yahoo.com/v8/finance/chart/{symbol}?interval=1d&range=1mo"
    with urlopen(Request(url, headers={"User-Agent":"Mozilla/5.0"}), timeout=10) as response:
        meta = json.load(response)["chart"]["result"][0]["meta"]
    if meta["instrumentType"] != "ETF" or meta["symbol"] != symbol or meta["currency"] != "USD":
        raise ValueError("USD ETF required")
    listed = day(meta["firstTradeDate"])
    return (listed.replace(day=28) + timedelta(days=4)).strftime("%Y-%m")


def collect_one(symbol, start, cutoff, first, sleep=time.sleep, expected=None, retry=True):
    for attempt, delay in enumerate((0, 10, 30, 60) if retry else (0,), 1):
        if delay:
            sleep(delay)
        try:
            prices = fetch(symbol, start, cutoff)
            valid = [d for d,p in prices.items() if p and math.isfinite(p) and p > 0]
            if (not expected or expected.issubset(valid)) and any(d < first for d in valid) and any(d >= first for d in valid):
                return prices, "OK", attempt
            reason = "INCOMPLETE"
        except HTTPError as e:
            if e.code not in (408, 429) and e.code < 500:
                return {}, "HTTP_" + str(e.code), attempt
            reason = "HTTP_" + str(e.code)
        except (URLError, OSError, TimeoutError):
            reason = "NETWORK"
        except (ValueError, KeyError, IndexError, TypeError):
            return {}, "INVALID", attempt
    return {}, reason, attempt


if __name__ == "__main__":
    if sys.argv[1] == "--lookup":
        print(first_month(sys.argv[2]))
        sys.exit()
    first = date.fromisoformat(sys.argv[1]+"-01")
    cutoff = date.fromisoformat(sys.argv[2])
    config = json.loads(sys.stdin.buffer.read())
    assets = config["assets"]
    with ThreadPoolExecutor(len(assets) if config.get("retry") else 6) as pool:
        expected = {date.fromisoformat(d) for d in config.get("expected", [])}
        results = dict(zip(assets, pool.map(lambda s: collect_one(
            s, first-timedelta(days=12), cutoff, first, expected=expected, retry=config.get("retry",False)), assets)))
    details = {s: f"{status}/{count}" for s, (_,status,count) in results.items()}
    if any(status != "OK" for _,status,_ in results.values()):
        print(json.dumps(dict(details=details)))
        sys.exit()
    data = {s: result[0] for s,result in results.items()}
    quotes = select(data, first)
    print(json.dumps(dict(details=details, quotes=quotes, positions=positions(quotes, assets, config["profiles"])),allow_nan=False))
