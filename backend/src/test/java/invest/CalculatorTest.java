package invest;

import java.math.BigDecimal;
import java.util.List;
import static invest.PortfolioCalculator.*;

public class CalculatorTest {
    static void check(BigDecimal actual, String expected) {
        if (actual.compareTo(new BigDecimal(expected)) != 0)
            throw new AssertionError(actual + " != " + expected);
    }

    static void reject(Runnable operation) {
        try { operation.run(); }
        catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("잘못된 입력이 통과했습니다.");
    }

    public static void main(String[] args) {
        var sample = Demo.sample(5);
        var r = calculate(sample, "SPY");
        check(r.start(), "1000");
        check(r.end(), "1046");
        check(r.portfolioPct(), "4.60");
        check(r.benchmarkPct(), "10");
        check(r.excessPp(), "-5.40");
        check(calculate(Demo.sample(10), "SPY").portfolioPct(), "6.40");
        var down = calculate(List.of(new Holding("SPY", 3, "10.20", "9.18")), "SPY");
        check(down.portfolioPct(), "-10");
        check(down.excessPp(), "0");
        reject(() -> new Holding("SPY", 3, "100", null));
        reject(() -> new Holding("SPY", 3, "100", "0"));
        reject(() -> new Holding("SPY", 3, "-1", "100"));
        reject(() -> new Holding("SPY", -1, "1", "1"));
        reject(() -> calculate(List.of(new Holding("SPY", 0, "1", "1")), "SPY"));
        reject(() -> calculate(sample, "QQQ"));
        reject(() -> calculate(List.of(sample.get(0), sample.get(0)), "SPY"));
        System.out.println("PASS: 평가금액, 수익률, 비중 변경, 하락, 오류 처리");
    }
}
