import 'demo_stub.dart' if (dart.library.js_interop) 'demo_web.dart' as demo;
import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;


const ink=Color(0xff1a2030), orange=Color(0xffff6410), muted=Color(0xff646f7c);
const tint=Color(0xfffff1e8);
const titleStyle=TextStyle(fontSize:28,fontWeight:FontWeight.w800,letterSpacing:-1.2,height:1.35);
const gap=SizedBox(height:18);
Widget panel(List<Widget> children)=>Container(
 padding:const EdgeInsets.all(24),margin:const EdgeInsets.only(bottom:16),
 decoration:BoxDecoration(color:Colors.white,borderRadius:BorderRadius.circular(24)),
 child:Column(crossAxisAlignment:CrossAxisAlignment.stretch,children:children));
Widget brand()=>const Text('investreport',style:TextStyle(fontSize:26,letterSpacing:-1.2,fontWeight:FontWeight.w900,color:orange));
void main() => runApp(MaterialApp(
  debugShowCheckedModeBanner:false,title:'InvestReport · 내 투자보고서',
  theme: ThemeData(colorScheme:ColorScheme.fromSeed(seedColor:orange).copyWith(primary:ink,onSurface:ink,surface:Colors.white),
  scaffoldBackgroundColor:const Color(0xfff2f4f6),useMaterial3:true,
  appBarTheme:const AppBarTheme(backgroundColor:Colors.white,centerTitle:true,surfaceTintColor:Colors.white)),
  home:const Reports()));

class ReportArt extends StatelessWidget{
 const ReportArt({super.key});
 @override Widget build(BuildContext context)=>SizedBox(height:148,child:Center(child:Stack(alignment:Alignment.center,children:[
 Container(width:168,height:116,decoration:BoxDecoration(color:tint,borderRadius:BorderRadius.circular(90))),
 Transform.rotate(angle:-.13,child:Container(width:91,height:118,padding:const EdgeInsets.all(14),
 decoration:BoxDecoration(color:Colors.white,borderRadius:BorderRadius.circular(14),boxShadow:const [BoxShadow(color:Color(0x24000000),blurRadius:18,offset:Offset(2,7))]),
 child:Column(crossAxisAlignment:CrossAxisAlignment.start,children:[
 for(double w in [54.0,34.0])Container(width:w,height:6,margin:const EdgeInsets.only(bottom:6),decoration:BoxDecoration(color:const Color(0xffdbe0e7),borderRadius:BorderRadius.circular(5))),
 const Spacer(),Row(mainAxisAlignment:MainAxisAlignment.spaceEvenly,crossAxisAlignment:CrossAxisAlignment.end,children:[
 for(int i=0;i<3;i++)Container(width:14,height:24.0+i*14,decoration:BoxDecoration(color:[const Color(0xffffc296),orange,ink][i],borderRadius:BorderRadius.circular(4)))])]))),
 const Positioned(right:9,bottom:3,child:CircleAvatar(radius:23,backgroundColor:orange,child:Icon(Icons.check_rounded,color:Colors.white,size:31)))
 ])));
}

class Reports extends StatefulWidget {
  const Reports({super.key});
  @override
  State<Reports> createState()=> _ReportsState();
}

class _ReportsState extends State<Reports>{
  final role=Uri.base.queryParameters['demo'];
  bool get preview => const ['A','B','C','D','E'].contains(role);
  @override
  void initState(){
    super.initState();
    if(preview) load();
  }
  final keyField=TextEditingController();
  List? rows;
  bool busy=false;
  String error='';
  @override
  void dispose(){keyField.dispose();super.dispose();}
  Future<void> load() async {
    setState((){busy=true;error='';});
    try{
      if(preview){
        final state=jsonDecode(demo.snapshot() ?? '{}');
        rows=(state['reports'] as List? ?? []).where((r)=>
          r['status']=='APPROVED' && r['customerId']==const {'A':1,'B':2,'C':3,'D':5,'E':6}[role!]).toList();
        return;
      }
      final r=await http.get(Uri.base.resolve('/api/me/reports'),
          headers:{'X-Report-Key':keyField.text.trim()}).timeout(const Duration(seconds:12));
      if(!mounted)return;
      if(r.statusCode!=200){rows=null;error='고객용 접속 코드를 확인하세요.';}
      else {rows=jsonDecode(utf8.decode(r.bodyBytes));}
    }catch(_){if(preview)rows=[];error='서버 연결을 확인한 후 다시 시도하세요.';}
    finally{if(mounted)setState((){busy=false;});}
  }

  @override Widget build(BuildContext context)=>Scaffold(
    appBar:AppBar(title:brand()),
    body:Center(child:ConstrainedBox(constraints:const BoxConstraints(maxWidth:530),child:ListView(
      padding:const EdgeInsets.fromLTRB(18,32,18,30),children:[
      if(rows==null) panel([
        const ReportArt(),gap,
        const Text('내 투자보고서',textAlign:TextAlign.center,style:titleStyle),
        const Text('한 달의 투자 성과와 자산 구성을 확인하세요.',textAlign:TextAlign.center,style:TextStyle(color:muted,height:2)),
        const SizedBox(height:28),
        TextField(controller:keyField,obscureText:true,onSubmitted:(_){if(!busy)load();},
          decoration:InputDecoration(prefixIcon:const Icon(Icons.lock_outline_rounded,size:20),hintText:'고객 접속 코드',filled:true,fillColor:const Color(0xfff4f6f8),border:OutlineInputBorder(borderRadius:BorderRadius.circular(14),borderSide:BorderSide.none))),
        gap,FilledButton(style:FilledButton.styleFrom(backgroundColor:ink,minimumSize:const Size(0,56),shape:RoundedRectangleBorder(borderRadius:BorderRadius.circular(14))),
          onPressed:busy?null:load,child:const Text('보고서 조회',style:TextStyle(fontSize:17,fontWeight:FontWeight.bold)))
      ]) else ...[
        if(preview) Text('고객 $role 체험 · 가상 데이터',style:const TextStyle(color:orange)),
        const Text('내 투자보고서',style:titleStyle),gap,
        if(rows!.isEmpty)panel([const ReportArt(),const Text('아직 승인된 보고서가 없습니다.',textAlign:TextAlign.center)]),
        for(final row in rows!) panel([ListTile(contentPadding:EdgeInsets.zero,
          leading:const CircleAvatar(backgroundColor:tint,child:Icon(Icons.description_rounded,color:orange)),
          title:Text('${row["month"]}    ${row["name"]}',style:const TextStyle(fontWeight:FontWeight.bold)),
          subtitle:Text("${row['profile']?['label'] ?? ''}  월간 수익률  ${row["performance"]["portfolioPct"]}%"),
          trailing:const Icon(Icons.chevron_right),onTap:()=>Navigator.push(context,MaterialPageRoute(builder:(_)=>Detail(row,preview:preview))))]),
        Row(mainAxisAlignment:MainAxisAlignment.center,children:[
          TextButton(onPressed:busy?null:load,child:const Text('새로고침')),
          if(preview) TextButton(onPressed:demo.home,child:const Text('역할 변경'))
          else TextButton(onPressed:busy?null:()=>setState((){rows=null;keyField.clear();error='';}),child:const Text('로그아웃'))])
      ],
      if(busy)const LinearProgressIndicator(),
      if(error.isNotEmpty)Text(error,style:const TextStyle(color:Colors.red)),
      const Text('가상 계좌  ·  승인된 보고서만 표시됩니다',textAlign:TextAlign.center,style:TextStyle(color:muted,fontSize:13))
    ]))));
}

class Detail extends StatelessWidget{
 final Map report;
 final bool preview;
 const Detail(this.report,{super.key,this.preview=false});
 @override Widget build(BuildContext context){
 final p=report['performance'];
 final List holdings=report['holdings'];
 double weight(dynamic h)=> h["shares"]*double.parse(h["endPrice"])/p["end"];
 final amount=p['end'].toStringAsFixed(2).replaceAllMapped(RegExp(r'(\d)(?=(\d{3})+\.)'),(m)=>'${m[1]},');
 return Scaffold(appBar:AppBar(title:Text('${report["month"]} · ${report["name"]}')),
 body:Center(child:ConstrainedBox(constraints:const BoxConstraints(maxWidth:580),child:ListView(
 padding:const EdgeInsets.all(16),children:[
 panel([Text(report['asOf']==null?'월말 평가금액 · USD':'${report['asOf']} 기준 평가금액 · USD',style:const TextStyle(color:muted)),Text('\$$amount',style:titleStyle),gap,
 Wrap(spacing:24,runSpacing:12,children:[for(final e in {'월간 수익률':'${p["portfolioPct"]}%','SPY':'${p["benchmarkPct"]}%','초과수익률':'${p["excessPp"]}%p'}.entries)
 Column(crossAxisAlignment:CrossAxisAlignment.start,children:[Text(e.key,style:const TextStyle(color:muted)),Text(e.value,style:const TextStyle(fontWeight:FontWeight.bold,fontSize:18))])])]),
 if(report['profile']!=null) panel([
   Text("${report['profile']['label']} · 목표 비중",style:const TextStyle(fontSize:18,fontWeight:FontWeight.bold)),
   gap, Wrap(spacing:14,runSpacing:8,children:[
    for(final entry in (report['profile']['targets'] as Map).entries)
     Text('${entry.key} ${entry.value}%')]),
   gap, const Text('매월 10만 달러 기준 모의 배분 · 정수 매수 후 미투자 잔액 제외',style:TextStyle(color:muted,fontSize:13))
 ]),
 panel([const Text('자산 구성',style:TextStyle(fontSize:19,fontWeight:FontWeight.bold)),
 for(final h in holdings)...[
 ListTile(contentPadding:EdgeInsets.zero,title:Text(h['symbol']),subtitle:Text('${h["shares"]}주 × ${h["endPrice"]}달러'),trailing:Text('${(weight(h)*100).toStringAsFixed(1)}%')),
 LinearProgressIndicator(value:weight(h).clamp(0,1),color:orange,backgroundColor:tint,minHeight:6,borderRadius:BorderRadius.circular(10))]]),
 panel([const Text('월간 성과',style:TextStyle(fontSize:19,fontWeight:FontWeight.bold)),gap,Text(report['summary'],style:const TextStyle(height:1.6)),
 if(report['note']!='')...[gap,const Text('담당자 설명',style:TextStyle(fontWeight:FontWeight.bold)),Text(report['note'])]]),
 for(final item in {'easy':'쉽게 설명','expert':'전문가 설명'}.entries)
   if((report[item.key] as String?)?.trim().isNotEmpty == true)
     panel([Material(color:Colors.white,child:ExpansionTile(tilePadding:EdgeInsets.zero,title:Text(item.value),
       children:[Text(report[item.key],style:const TextStyle(height:1.6))]))]),
 Text(preview?'체험용 가상 계좌 · Yahoo Finance 종가 기준':'가상 계좌 · Yahoo Finance 종가 기준\n월중 매매, 입출금, 배당, 비용 제외',style:const TextStyle(color:muted))
 ]))));
 }
}
