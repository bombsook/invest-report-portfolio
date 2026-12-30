import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:invest_report/main.dart';
void main(){
  testWidgets('승인된 맞춤 설명 두 가지 펼치기',(tester) async {
    await tester.pumpWidget(MaterialApp(home:Detail({
      'month':'2026-11','name':'고객 C','summary':'성과','note':'',
      'easy':'쉬운 문장','expert':'기여도 설명',
      'performance':{'end':200,'portfolioPct':4,'benchmarkPct':3,'excessPp':1},
      'holdings':[]
    })));
    for(final entry in {'쉽게 설명':'쉬운 문장','전문가 설명':'기여도 설명'}.entries){
      await tester.scrollUntilVisible(find.text(entry.key),100);
      await tester.ensureVisible(find.text(entry.key));
      await tester.tap(find.text(entry.key));
      await tester.pumpAndSettle();
      expect(find.text(entry.value),findsOneWidget);
    }
  });
  testWidgets('고객 보고서의 종목 비중과 승인 설명 표시',(tester) async {
    await tester.pumpWidget(MaterialApp(home:Detail({
      'month':'2026-11','name':'고객 A','summary':'월간 성과','note':'검토 완료',
      'performance':{'end':200,'portfolioPct':4,'benchmarkPct':3,'excessPp':1},
      'holdings':[{'symbol':'SPY','shares':1,'endPrice':'100'}]
    })));
    expect(find.text('50.0%'),findsOneWidget);
    expect(find.text('검토 완료'),findsOneWidget);
  });
}
