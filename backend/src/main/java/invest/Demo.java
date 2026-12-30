package invest;

import java.util.List;
import java.util.Scanner;
import static invest.PortfolioCalculator.*;

public class Demo {
    // 종목, 보유수량, 전월 말 가격, 당월 말 가격 순서로 입력한다.
    static List<Holding> sample(int spyShares) {
        return List.of(
            new Holding("SPY", spyShares, "100", "110"),
            new Holding("BND", 3, "100", "102"),
            new Holding("GLD", 2, "100", "95")
        );
    }

    static void show(int shares) {
        var holdings = sample(shares);
        var result = calculate(holdings, "SPY");
        System.out.println("\nInvestReport  /  01   월간 가격수익률   ·   가상 데이터 (USD)");
        System.out.println("기간 중 수량 고정, 배당과 비용 제외\n");
        System.out.println("종목       수량     전월 말 평가액    당월 말 평가액");
        for (var item : holdings) {
            System.out.printf("%-6s %7d %,16.2f %,16.2f%n", item.symbol(), item.shares(),
                              item.startValue(), item.endValue());
        }
        System.out.println("------------------------------------------------");
        System.out.printf("합계           %,16.2f %,16.2f%n", result.start(), result.end());
        System.out.printf("%n포트폴리오  %+.2f%%    SPY  %+.2f%%    초과수익률  %+.2f%%p%n",
                          result.portfolioPct(), result.benchmarkPct(), result.excessPp());
    }

    public static void main(String[] args) {
        try (var input = new Scanner(System.in)) {
            show(5);
            while (true) {
                System.out.print("\nSPY 수량을 바꿔보세요 (예: 10, 종료는 Enter) > ");
                if (!input.hasNextLine()) return;
                String line = input.nextLine().trim();
                if (line.isEmpty()) return;
                try { show(Integer.parseInt(line)); }
                catch (NumberFormatException e) { System.out.println("정수로 입력해 주세요."); }
                catch (IllegalArgumentException e) { System.out.println(e.getMessage()); }
            }
        }
    }
}
