package invest;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.HashSet;
import java.util.List;

public final class PortfolioCalculator {
    private PortfolioCalculator() {}

    // 1. 한 종목에 필요한 입력값. 기간 중 매매와 입출금이 없는 예제다.
    public record Holding(String symbol, int shares, String startPrice, String endPrice) {
        public Holding {
            if (symbol == null || symbol.isBlank()) throw new IllegalArgumentException("종목명 누락");
            if (shares < 0) throw new IllegalArgumentException(symbol + " 수량은 음수일 수 없습니다.");
            price(symbol, startPrice);
            price(symbol, endPrice);
        }

        public BigDecimal startValue() {
            return new BigDecimal(startPrice).multiply(BigDecimal.valueOf(shares));
        }

        public BigDecimal endValue() {
            return new BigDecimal(endPrice).multiply(BigDecimal.valueOf(shares));
        }
    }

    // 2. 누락 가격을 0으로 채우면 실제 손실처럼 보이므로 계산을 중단한다.
    private static BigDecimal price(String symbol, String text) {
        if (text == null || !text.matches("[0-9]+([.][0-9]+)?"))
            throw new IllegalArgumentException(symbol + " 가격 누락 또는 숫자 형식 오류");
        BigDecimal value = new BigDecimal(text);
        if (value.signum() <= 0) throw new IllegalArgumentException(symbol + " 가격은 0보다 커야 합니다.");
        return value;
    }

    public record Result(BigDecimal start, BigDecimal end, BigDecimal portfolioPct,
                         BigDecimal benchmarkPct, BigDecimal excessPp) {}

    // 3. 가격수익률(%) = (기말 금액 - 기초 금액) × 100 ÷ 기초 금액
    private static BigDecimal percent(BigDecimal start, BigDecimal end) {
        return end.subtract(start).movePointRight(2).divide(start, MathContext.DECIMAL128);
    }

    public record Attribution(String symbol, BigDecimal openingWeightPct, BigDecimal returnPct, BigDecimal contributionPp) {}

    public static Attribution attribution(Holding h, BigDecimal total) {
        return new Attribution(h.symbol(),
            rounded(h.startValue().movePointRight(2).divide(total, MathContext.DECIMAL128)),
            rounded(percent(new BigDecimal(h.startPrice()), new BigDecimal(h.endPrice()))),
            rounded(h.endValue().subtract(h.startValue()).movePointRight(2).divide(total, MathContext.DECIMAL128)));
    }

    private static BigDecimal rounded(BigDecimal number) {
        return number.setScale(2, RoundingMode.HALF_UP);
    }

    // 4. 각 종목 평가금액을 더하고, 전체 수익률을 벤치마크와 비교한다.
    public static Result calculate(List<Holding> holdings, String benchmark) {
        BigDecimal start = BigDecimal.ZERO;
        BigDecimal end = BigDecimal.ZERO;
        BigDecimal benchmarkPct = null;
        var seen = new HashSet<String>();

        for (Holding item : holdings) {
            if (!seen.add(item.symbol())) throw new IllegalArgumentException("종목 중복 " + item.symbol());
            start = start.add(item.startValue());
            end = end.add(item.endValue());
            if (item.symbol().equals(benchmark)) {
                benchmarkPct = percent(new BigDecimal(item.startPrice()), new BigDecimal(item.endPrice()));
            }
        }

        if (start.signum() == 0) throw new IllegalArgumentException("기초 평가금액이 0입니다.");
        if (benchmarkPct == null) throw new IllegalArgumentException("벤치마크 가격 누락");
        BigDecimal portfolioPct = percent(start, end);
        BigDecimal excessPp = portfolioPct.subtract(benchmarkPct);
        return new Result(start, end, rounded(portfolioPct), rounded(benchmarkPct), rounded(excessPp));
    }
}
