"""Build integer lots from model weights, without inventing any trade history."""
from decimal import Decimal


def positions(quotes, assets, profiles):
    opening = min(q["day"] for q in quotes)
    prices = {q["symbol"]: Decimal(str(q["price"])) for q in quotes if q["day"] == opening}
    accounts = {}
    for profile in profiles:
        lots = {}
        for category, weight in profile["targets"].items():
            symbols = [s for s, c in assets.items() if c == category]
            if not symbols or not weight:
                continue
            budget = Decimal(100000) * weight / 100 / len(symbols)
            for symbol in symbols:
                shares = int(budget / prices[symbol])
                if shares:
                    lots[symbol] = shares
        accounts[str(profile["id"])] = lots
    return accounts
