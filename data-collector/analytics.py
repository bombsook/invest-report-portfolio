"""ETF return analytics. Use only observed adjusted closes, never forward-fill."""
import json
import math
import statistics
import sys
from concurrent.futures import ThreadPoolExecutor
from datetime import date, timedelta
from urllib.request import Request, urlopen
import calendar
from collector import day


def history(symbol, start, last):
    epoch = lambda d: calendar.timegm(d.timetuple())
    url = (f"https://query1.finance.yahoo.com/v8/finance/chart/{symbol}?interval=1d"
           f"&period1={epoch(start)}&period2={epoch(last + timedelta(days=1))}&includeAdjustedClose=true")
    with urlopen(Request(url, headers={"User-Agent": "Mozilla/5.0"}),timeout=12) as response:
        result = json.load(response)["chart"]["result"][0]
    meta = result["meta"]
    if meta["symbol"] != symbol or meta["currency"] != "USD" or meta["instrumentType"] != "ETF":
        raise ValueError("instrument")
    values = result["indicators"]["adjclose"][0]["adjclose"]
    # Keep timestamps even when all instruments lack an adjusted close.
    return {day(t):values[i] if i < len(values) else None
            for i,t in enumerate(result["timestamp"]) if start<=day(t)<=last}


def month_id(d):
    return d.year*12+d.month-1


def persistence(prices, month_ends, window):
    wins = samples = 0
    for m in sorted(month_ends):
        # The signal ends at m, and the next full month is the outcome.
        keys = [month_ends.get(i) for i in (m-window, m, m+1)]
        if not all(k in prices for k in keys):
            continue
        start, signal, outcome = [prices[k] for k in keys]
        if signal > start:
            samples += 1
            wins += int(outcome > signal)
    return dict(wins=wins, samples=samples, rate=round(100*wins/samples,1) if samples else None)


def analyze(data, last_complete):
    calendar_days = sorted(set().union(*(prices.keys() for prices in data.values())))
    missing = []
    valid = set()
    for d in calendar_days:
        absent = [sym for sym, p in data.items()
                  if not (p.get(d) and math.isfinite(p[d]) and p[d] > 0)]
        if absent:
            missing.append(dict(date=d.isoformat(), symbols=absent))
        else:
            valid.add(d)
    # Filtering before pairing would silently convert a multi-session move into one day.
    pairs = [(a,b) for a,b in zip(calendar_days, calendar_days[1:]) if a in valid and b in valid]
    if len(pairs) < 2:
        return dict(error="insufficient", n=len(pairs), missing=missing, rows=[])
    start, end = pairs[0][0], pairs[-1][1]
    # Never substitute an earlier close for a missing month-end.
    ends = {month_id(d):d for d in calendar_days if month_id(d)<=last_complete}
    ends = {m:d for m,d in ends.items() if start<=d<=end and d in valid}
    returns = {}
    rows = []
    for sym, prices in data.items():
        r = [prices[b]/prices[a]-1 for a,b in pairs]
        returns[sym] = r
        sigma = statistics.stdev(r)
        rows.append(dict(symbol=sym,n=len(r),daily=round(100*sigma,3) if sigma is not None else None,
                         annual=round(100*sigma*math.sqrt(252),2) if sigma is not None else None,
                         periods={str(w):persistence(prices,ends,w) for w in (1,3,6,12)}))
    for row in rows:
        a = returns[row["symbol"]]
        row["pairs"] = []
        for b in returns.values():
            try:
                corr = statistics.correlation(a,b)
            except statistics.StatisticsError:
                corr = None
            row["pairs"].append(dict(r=round(corr,3) if corr is not None else None,n=len(pairs)))
    return dict(start=start.isoformat(),end=end.isoformat(),n=len(pairs),missing=missing,
                excluded=len(calendar_days)-1-len(pairs),rows=rows)


if __name__ == "__main__":
    last = date.fromisoformat(sys.argv[1])
    start = last.replace(year=last.year-5, day=min(last.day,calendar.monthrange(last.year-5,last.month)[1])) + timedelta(days=1)
    symbols = json.loads(sys.stdin.buffer.read())
    with ThreadPoolExecutor(6) as pool:
        data = dict(zip(symbols,pool.map(lambda symbol: history(symbol,start,last),symbols)))
    # Exclude an unfinished calendar month even if the exchange has closed for today.
    last_complete = month_id(last) - int(last.day != calendar.monthrange(last.year,last.month)[1])
    print(json.dumps(analyze(data,last_complete),allow_nan=False))
