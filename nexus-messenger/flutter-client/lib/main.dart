import 'dart:ui';
import 'package:flutter/services.dart';
import 'package:flutter/material.dart';
void main() => runApp(const PrimeApp());
class PrimeApp extends StatelessWidget {
 const PrimeApp({super.key});
 @override Widget build(BuildContext context) => MaterialApp(debugShowCheckedModeBanner:false, theme:ThemeData.dark(useMaterial3:true), home:const PrimeHome());
}
class PrimeHome extends StatefulWidget {
 const PrimeHome({super.key});
 @override State<PrimeHome> createState()=>_PrimeHomeState();
}
class _PrimeHomeState extends State<PrimeHome> {
 final chats=['Алексей','Даша','Разработка игр','Проекты','Нейросети'];
 final modules=['PRIME MEMORY','PRIME RADAR','PRIME GUARDIAN','PRIME NEXUS','PRIME AGENT','PRIME FLOW','Private Vault','Ghost Mode'];
 final histories=<String,List<String>>{};
 String query='';
 Widget glass(Widget child)=>ClipRRect(borderRadius:BorderRadius.circular(24),child:BackdropFilter(filter:ImageFilter.blur(sigmaX:12,sigmaY:12),child:Container(decoration:BoxDecoration(gradient:LinearGradient(colors:[Colors.white.withOpacity(.13),Colors.white.withOpacity(.035)]),border:Border.all(color:Colors.white24),borderRadius:BorderRadius.circular(24)),child:child)));
 Widget shell(String title,Widget body)=>Scaffold(backgroundColor:Colors.transparent,appBar:AppBar(title:Text(title),backgroundColor:Colors.transparent),body:SafeArea(child:Padding(padding:const EdgeInsets.all(16),child:body)));
 Widget background(Widget child)=>Container(decoration:const BoxDecoration(gradient:LinearGradient(begin:Alignment.topLeft,end:Alignment.bottomRight,colors:[Color(0xff385675),Color(0xff101f32),Color(0xff080e19)])),child:child);
 void openChat(String name){Navigator.push(context,MaterialPageRoute(builder:(_)=>background(ChatPage(name:name,messages:histories.putIfAbsent(name,()=>[])))));}
 @override Widget build(BuildContext context)=>background(shell('Nexsus prime',Column(children:[
 glass(TextField(onChanged:(v)=>setState(()=>query=v),decoration:const InputDecoration(prefixIcon:Icon(Icons.search),hintText:'Поиск чатов',border:InputBorder.none))),
 const SizedBox(height:12),
 glass(ListTile(leading:const Icon(Icons.hub_outlined),title:const Text('PRIME COMMAND'),trailing:const Icon(Icons.chevron_right),onTap:()=>Navigator.push(context,MaterialPageRoute(builder:(_)=>background(shell('PRIME COMMAND',ListView(children:modules.map((m)=>glass(ListTile(title:Text(m),subtitle:Text(['PRIME MEMORY','PRIME RADAR','PRIME GUARDIAN','PRIME AGENT','PRIME FLOW'].contains(m)?'Локальный анализ':'Ожидает переноса'),onTap:['PRIME MEMORY','PRIME RADAR','PRIME GUARDIAN','PRIME AGENT','PRIME FLOW'].contains(m)?()=>Navigator.push(context,MaterialPageRoute(builder:(_)=>background(['PRIME AGENT','PRIME FLOW'].contains(m)?PrimeItemsPage(agent:m=='PRIME AGENT',messages:histories.values.expand((v)=>v).toList()):PrimeModulePage(module:m,messages:histories.values.expand((v)=>v).toList())))):null))).toList()))))))),
 const SizedBox(height:12),
 glass(ListTile(leading:const Icon(Icons.security),title:const Text('Конфиденциальность'),onTap:()=>Navigator.push(context,MaterialPageRoute(builder:(_)=>background(const PrivacyPage()))))),
 const SizedBox(height:12),
 const Text('Демонстрационный режим'),
 Expanded(child:ListView(children:chats.where((n)=>n.toLowerCase().contains(query.toLowerCase())).map((n)=>Padding(padding:const EdgeInsets.only(top:8),child:glass(ListTile(leading:CircleAvatar(child:Text(n[0])),title:Text(n),subtitle:const Text('Локальная переписка'),onTap:()=>openChat(n))))).toList()))
 ])));
}
class ChatPage extends StatefulWidget {
 final String name; final List<String> messages;
 const ChatPage({super.key,required this.name,required this.messages});
 @override State<ChatPage> createState()=>_ChatPageState();
}
class _ChatPageState extends State<ChatPage>{
 final controller=TextEditingController();
 @override void dispose(){controller.dispose();super.dispose();}
 void send(){final text=controller.text.trim();if(text.isEmpty)return;setState((){widget.messages.add(text);controller.clear();});}
 @override Widget build(BuildContext context)=>Scaffold(backgroundColor:Colors.transparent,appBar:AppBar(title:Text(widget.name),backgroundColor:Colors.transparent),body:SafeArea(child:Column(children:[Expanded(child:ListView.builder(itemCount:widget.messages.length,itemBuilder:(_,i)=>Align(alignment:Alignment.centerRight,child:Card(child:Padding(padding:const EdgeInsets.all(14),child:Text(widget.messages[i])))))),Padding(padding:const EdgeInsets.all(12),child:Row(children:[Expanded(child:TextField(controller:controller,maxLength:4000,decoration:const InputDecoration(hintText:'Сообщение',counterText:''))),IconButton(onPressed:send,icon:const Icon(Icons.send))]))])));
}

class PrivacyPage extends StatefulWidget {
 const PrivacyPage({super.key});
 @override State<PrivacyPage> createState()=>_PrivacyPageState();
}
class _PrivacyPageState extends State<PrivacyPage> {
 static const channel=MethodChannel('nexsus/privacy');
 bool? secure;
 String status='Загрузка настроек';
 bool busy=false;
 @override void initState(){super.initState();load();}
 Future<void> load() async {
  try { final value=await channel.invokeMethod<bool>('getSecure'); if(mounted)setState((){secure=value;status='Системная защита Android';}); }
  catch(e){if(mounted)setState(()=>status='Нативный модуль недоступен');}
 }
 Future<void> change(bool value) async {
  setState(()=>busy=true);
  try { await channel.invokeMethod<bool>('setSecure',{'enabled':value}); if(mounted)setState(()=>secure=value); }
  catch(e){if(mounted)setState(()=>status='Не удалось изменить настройку');}
  finally {if(mounted)setState(()=>busy=false);}
 }
 @override Widget build(BuildContext context)=>Scaffold(backgroundColor:Colors.transparent,appBar:AppBar(title:const Text('Конфиденциальность'),backgroundColor:Colors.transparent),body:SafeArea(child:SwitchListTile(title:const Text('Защита экрана'),subtitle:Text(status),value:secure??false,onChanged:secure==null||busy?null:change)));
}

class PrimeModulePage extends StatefulWidget {
 final String module;
 final List<String> messages;
 const PrimeModulePage({super.key,required this.module,required this.messages});
 @override State<PrimeModulePage> createState()=>_PrimeModulePageState();
}
class _PrimeModulePageState extends State<PrimeModulePage> {
 static const channel=MethodChannel('nexsus/prime');
 final query=TextEditingController();
 List<String> results=[];
 String status='Введите запрос';
 bool busy=false;
 @override void dispose(){query.dispose();super.dispose();}
 Future<void> run() async {
  setState((){busy=true;results=[];status='Обработка';});
  final method={'PRIME MEMORY':'memory','PRIME RADAR':'radar','PRIME GUARDIAN':'guardian'}[widget.module]!;
  try {
   final values=await channel.invokeListMethod<String>(method,{'query':query.text,'messages':widget.messages});
   if(mounted)setState((){results=values??[];status='Найдено: ${results.length}';});
  } catch(e){if(mounted)setState(()=>status='Модуль недоступен');}
  finally {if(mounted)setState(()=>busy=false);}
 }
 @override Widget build(BuildContext context)=>Scaffold(backgroundColor:Colors.transparent,appBar:AppBar(title:Text(widget.module),backgroundColor:Colors.transparent),body:SafeArea(child:Padding(padding:const EdgeInsets.all(16),child:Column(children:[
 if(widget.module!='PRIME RADAR') TextField(controller:query,maxLength:8000,decoration:InputDecoration(hintText:widget.module=='PRIME GUARDIAN'?'Вставьте ссылку':'Поиск сообщений')),
 FilledButton(onPressed:busy?null:run,child:const Text('Проверить')),
 Text(status),
 const Text('Локальные правила, без ИИ и сетевых запросов'),
 Expanded(child:ListView.builder(itemCount:results.length,itemBuilder:(_,i)=>Card(child:Padding(padding:const EdgeInsets.all(16),child:Text(results[i])))))
 ])))));
}

class PrimeItemsPage extends StatefulWidget {
 final bool agent;
 final List<String> messages;
 const PrimeItemsPage({super.key,required this.agent,required this.messages});
 @override State<PrimeItemsPage> createState()=>_PrimeItemsPageState();
}
class _PrimeItemsPageState extends State<PrimeItemsPage> {
 static const channel=MethodChannel('nexsus/prime');
 final input=TextEditingController();
 List<String> items=[],done=[],suggestions=[];
 bool busy=true;
 String status='';
 String get kind=>widget.agent?'tasks':'rules';
 @override void initState(){super.initState();load();}
 @override void dispose(){input.dispose();super.dispose();}
 Future<List<String>> read(String key) async => await channel.invokeListMethod<String>('loadItems',{'kind':key})??[];
 Future<void> load() async {
  try {
   final a=await read(kind);
   final b=widget.agent?await read('done'):<String>[];
   final s=widget.agent?await channel.invokeListMethod<String>('tasks',{'messages':widget.messages})??<String>[]:<String>[];
   if(mounted)setState((){items=a;done=b;suggestions=s;busy=false;});
  } catch(e){if(mounted)setState(()=>status='Хранилище недоступно');}
 }
 Future<void> save(String key,List<String> values) async {
  setState(()=>busy=true);
  try {
   await channel.invokeMethod<bool>('saveItems',{'kind':key,'items':values});
   if(mounted)setState((){if(key=='done'){done=values;}else{items=values;}status='Сохранено';});
  } catch(e){if(mounted)setState(()=>status='Ошибка сохранения');}
  finally{if(mounted)setState(()=>busy=false);}
 }
 @override Widget build(BuildContext context)=>Scaffold(backgroundColor:Colors.transparent,appBar:AppBar(title:Text(widget.agent?'PRIME AGENT':'PRIME FLOW')),body:SafeArea(child:ListView(padding:const EdgeInsets.all(16),children:[
 TextField(controller:input,maxLength:120,decoration:InputDecoration(hintText:widget.agent?'Новая задача':'Ключевое слово')),
 FilledButton(onPressed:busy?null:(){final value=input.text.trim();if(value.isNotEmpty&&!items.contains(value)&&items.length<500){save(kind,[...items,value]);input.clear();}},child:const Text('Добавить')),
 Text(status),
 if(widget.agent) ...suggestions.where((s)=>!items.contains(s)).map((s)=>ListTile(title:Text(s),trailing:IconButton(icon:const Icon(Icons.add),onPressed:busy||items.length>=500?null:()=>save(kind,[...items,s])))),
 ...items.map((s)=>Card(child:ListTile(title:Text(s),leading:widget.agent?Checkbox(value:done.contains(s),onChanged:busy?null:(v)=>save('done',v==true?[...done,s]:done.where((x)=>x!=s).toList())):null,subtitle:widget.agent?null:Text(widget.messages.where((m)=>m.toLowerCase().contains(s.toLowerCase())).join('\n')),trailing:IconButton(icon:const Icon(Icons.delete_outline),onPressed:busy?null:()=>save(kind,items.where((x)=>x!=s).toList()))))),
 const Text('Локальное хранение без дополнительного шифрования. Telegram не подключён.')
 ])));
}
