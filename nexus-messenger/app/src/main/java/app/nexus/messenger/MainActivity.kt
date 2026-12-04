package app.nexus.messenger

import android.os.Bundle
import androidx.compose.ui.platform.LocalContext
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

class MainActivity : ComponentActivity() {
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  enableEdgeToEdge()
  val current = display?.mode
  val fastest = display?.supportedModes?.filter { it.physicalWidth == current?.physicalWidth && it.physicalHeight == current?.physicalHeight }?.maxByOrNull { it.refreshRate }
  if (fastest != null) window.attributes = window.attributes.apply { preferredDisplayModeId = fastest.modeId }
  NexusPrivacy(this).applyWindowProtection(this)
  setContent { MaterialTheme(colorScheme = darkColorScheme(primary=Color(0xFF9DCBFF),onPrimary=Color(0xFF102D49),surface=Color(0xFF14283C),onSurface=Color(0xFFE6EFF9),outline=Color(0xFF718DA9))) { Nexus() } }
 }
}
private val glass = RoundedCornerShape(24.dp)
@Composable fun Glass(label: String, action: () -> Unit) {
 Row(Modifier.fillMaxWidth().clip(glass).liquidGlass().glassLighting().clickable(role=androidx.compose.ui.semantics.Role.Button,onClick=action).heightIn(min=56.dp).padding(horizontal=18.dp,vertical=14.dp),verticalAlignment=Alignment.CenterVertically) {
  Text(label,color=Color.White,fontSize=17.sp,modifier=Modifier.weight(1f))
  Spacer(Modifier.width(12.dp))
  Text("›",color=Color(0xFF9DCBFF),fontSize=24.sp)
 }
}
@Composable fun Nexus() {
 val activity = LocalContext.current as android.app.Activity
 val privacy = remember { NexusPrivacy(activity) }
 val themePrefs = remember { activity.getSharedPreferences("nexus_appearance",0) }
 var themeIndex by remember { mutableStateOf(themePrefs.getInt("theme",0).coerceIn(0,3)) }
 var brightness by remember { mutableStateOf(themePrefs.getFloat("brightness",1f).coerceIn(0.35f,1f)) }
 val palettes = remember { listOf(listOf(0xFF52799F,0xFF173653,0xFF091725),listOf(0xFF202020,0xFF080808,0xFF000000),listOf(0xFF76558E,0xFF302044,0xFF130D20),listOf(0xFF537F78,0xFF193B39,0xFF091B1A)) }
 var secure by remember { mutableStateOf(privacy.blockScreenshots) }
 var screen by rememberSaveable { mutableStateOf(0) }
 var commandOrigin by rememberSaveable { mutableStateOf(2) }
 var moduleOrigin by rememberSaveable { mutableStateOf(5) }
 val drafts = remember { mutableStateMapOf<String,String>() }
 var contact by rememberSaveable { mutableStateOf("Алексей") }
 var search by rememberSaveable { mutableStateOf("") }
 val chatMessages = remember { mutableStateMapOf<String,List<String>>() }
 val messages = remember { derivedStateOf { chatMessages.values.flatten().takeLast(1000) } }.value
 val currentMessages = chatMessages[contact] ?: listOf("Демонстрационный чат")
 fun back() { screen = when(screen) { 10 -> commandOrigin; in 6..9, in 11..16 -> moduleOrigin; 4 -> 3; 3,5 -> 2; else -> 0 } }
 BackHandler(screen != 0) { back() }
 var visible by remember(screen) { mutableStateOf(false) }
 LaunchedEffect(screen) { visible = true }
 val opacity by animateFloatAsState(if(visible) 1f else 0f, tween(220), label="screenFade")
 Box(Modifier.fillMaxSize().drawWithCache {
  val shades = palettes[themeIndex].map { Color(it).let { shade -> Color(shade.red*brightness,shade.green*brightness,shade.blue*brightness) } }
  val backdrop = Brush.radialGradient(shades, center = androidx.compose.ui.geometry.Offset(size.width * 0.22f, size.height * 0.12f), radius = maxOf(size.width, size.height) * 0.95f)
  onDrawBehind { drawRect(backdrop) }
 }) {
 key(screen) { Column(Modifier.fillMaxSize().graphicsLayer { alpha = opacity }.safeDrawingPadding().imePadding().padding(18.dp).then(if(screen==3) Modifier else Modifier.verticalScroll(rememberScrollState())),verticalArrangement=Arrangement.spacedBy(12.dp)) {
 if(screen != 0) TextButton(onClick={back()},contentPadding=PaddingValues(horizontal=8.dp,vertical=4.dp)) { Text("‹  Назад",color=Color(0xFFC3D9F2),fontSize=16.sp) }
 Text(listOf("Nexsus prime","Вход в Telegram","Чаты","Переписка","Профиль","Настройки","NEXUS Privacy","Private Vault","Ghost Mode","NEXUS Themes","PRIME COMMAND","PRIME MEMORY","PRIME RADAR","PRIME GUARDIAN","PRIME NEXUS","PRIME AGENT","PRIME FLOW")[screen],fontSize=30.sp,fontWeight=FontWeight.SemiBold,color=Color.White)
 when(screen) {
 0 -> { Spacer(Modifier.height(36.dp)); Text("Ваше пространство для общения",fontSize=28.sp,fontWeight=FontWeight.Medium,color=Color.White); Text("Локальная демонстрация • Telegram не подключён",color=Color(0xFFB8CADC)); Glass("Статус подключения Telegram"){screen=1}; Glass("Посмотреть демо"){screen=2} }
 1 -> { Column(Modifier.fillMaxWidth().clip(glass).liquidGlass().glassLighting().padding(20.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) { Text("Подключение аккаунта",color=Color.White,fontSize=21.sp,fontWeight=FontWeight.SemiBold); Text("TDLib не подключена",color=Color(0xFF9DCBFF)); Text("Авторизация пока недоступна. Не вводите реальные данные.",color=Color(0xFFB8CADC)) }; Glass("Открыть демонстрацию"){screen=2} }
 2 -> { Text("Локальный режим · Telegram не подключён",color=Color(0xFFB8CADC),fontSize=13.sp); Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) { OutlinedButton(onClick={commandOrigin=2;screen=10},modifier=Modifier.weight(1f),shape=glass){Text("PRIME COMMAND",color=Color.White,fontSize=12.sp)}; OutlinedButton(onClick={screen=5},modifier=Modifier.weight(1f),shape=glass){Text("Настройки",color=Color.White)} }; OutlinedTextField(search,{search=it.take(120)},placeholder={Text("Поиск чатов")},singleLine=true,shape=glass,modifier=Modifier.fillMaxWidth()); if(search.isNotBlank() && listOf("Алексей","Даша","Разработка игр","Проекты","Нейросети / AI").none { it.contains(search.trim(),ignoreCase=true) }) Text("Чаты не найдены",color=Color(0xFFB8CADC)); listOf("Алексей","Даша","Разработка игр","Проекты","Нейросети / AI").forEachIndexed { index, name -> if(name.contains(search.trim(),ignoreCase=true)) ChatCard(name,index,chatMessages[name]?.lastOrNull(),drafts[name].orEmpty()){contact=name;screen=3} } }
 3 -> { Conversation(contact,currentMessages,drafts[contact].orEmpty(),{drafts[contact]=it},{screen=4},{val draft=drafts[contact].orEmpty().trim();if(draft.isNotEmpty()){chatMessages[contact]=listOf("Демонстрационный чат")+(currentMessages.drop(1)+draft).takeLast(199);drafts.remove(contact)}}) }
 4 -> { Column(Modifier.fillMaxWidth().clip(glass).liquidGlass().glassLighting().padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally) { Box(Modifier.size(88.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Brush.linearGradient(listOf(Color(0xFF527DAA),Color(0xFF263D55)))),contentAlignment=Alignment.Center){Text(contact.take(1),fontSize=36.sp,color=Color.White)}; Spacer(Modifier.height(16.dp)); Text(contact,fontSize=26.sp,color=Color.White,fontWeight=FontWeight.SemiBold); Text("Демонстрационный профиль",color=Color.LightGray) }; Glass("Открыть переписку"){screen=3}; Text("Данные Telegram пока недоступны",color=Color.LightGray) }
 5 -> { SideEffect { moduleOrigin=5 }; Glass("PRIME FLOW"){screen=16}; Glass("PRIME AGENT"){screen=15}; Glass("PRIME NEXUS"){screen=14}; Glass("PRIME GUARDIAN"){screen=13}; Glass("PRIME RADAR"){screen=12}; Glass("PRIME MEMORY"){screen=11}; Glass("PRIME COMMAND"){commandOrigin=5;screen=10}; Glass("NEXUS Privacy"){screen=6}; Glass("Private Vault"){screen=7}; Glass("Ghost Mode"){screen=8}; Glass("NEXUS Themes"){screen=9}; listOf("Аккаунт","Уведомления","Данные и память","Оформление","Язык: Русский").forEach { Text(it,modifier=Modifier.fillMaxWidth().clip(glass).liquidGlass().glassLighting().padding(18.dp),color=Color.White) }; Text("Nexsus prime 0.1 • Неофициальный клиент • Прототип",color=Color.LightGray) }
 6 -> { Row(Modifier.fillMaxWidth().clip(glass).liquidGlass().glassLighting().padding(16.dp),verticalAlignment=Alignment.CenterVertically) { Column(Modifier.weight(1f)){Text("Защита экрана",color=Color.White);Text("Запрет снимков и записи экрана средствами Android",color=Color.LightGray,fontSize=12.sp)}; Switch(checked=secure,onCheckedChange={secure=it;privacy.blockScreenshots=it;privacy.applyWindowProtection(activity)}) }; Text("Биометрия и автоблокировка доступны в Private Vault; общая блокировка приложения пока не реализована.",color=Color.LightGray) }
 7 -> { VaultScreen() }
 8 -> { GhostSettings() }
 11 -> { MemoryScreen(messages) }
 12 -> { RadarScreen(messages) }
 13 -> { GuardianScreen() }
 14 -> { NexusGraph(messages) }
 15 -> { AgentScreen(messages) }
 16 -> { FlowScreen(messages) }
 10 -> { PrimeCommand { target -> moduleOrigin=10; if(target==6){secure=true;privacy.blockScreenshots=true;privacy.applyWindowProtection(activity)};screen=target } }
 9 -> { Text("Яркость фона",color=Color.White); Slider(value=brightness,onValueChange={brightness=it;themePrefs.edit().putFloat("brightness",it).apply()},valueRange=0.35f..1f); Glass("Сбросить оформление"){themeIndex=0;brightness=1f;themePrefs.edit().putInt("theme",0).putFloat("brightness",1f).apply()}; Text("Цветовая палитра",color=Color.White); listOf("Midnight Blue","AMOLED Black","Deep Purple","Emerald Glass").forEachIndexed { index,name ->
 Row(Modifier.fillMaxWidth().clip(glass).liquidGlass().clickable { themeIndex=index;themePrefs.edit().putInt("theme",index).apply() }.padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
 Row(Modifier.weight(1f),verticalAlignment=Alignment.CenterVertically) { palettes[index].forEach { shade -> Box(Modifier.size(22.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(shade))) }; Spacer(Modifier.width(12.dp)); Text(name,color=Color.White) }
 RadioButton(selected=themeIndex==index,onClick={themeIndex=index;themePrefs.edit().putInt("theme",index).apply()})
 }
 } }
 }
 } }
 }
}

@Composable private fun ChatCard(name: String, index: Int, latest: String?, draft: String, action: () -> Unit) {
 val colors = listOf(0xFF527DAA,0xFF987AAB,0xFF468F91,0xFFB18B65,0xFF6279B7)
 Row(Modifier.fillMaxWidth().clip(glass).liquidGlass().glassLighting().clickable(role=androidx.compose.ui.semantics.Role.Button,onClick=action).heightIn(min=76.dp).padding(12.dp), verticalAlignment=Alignment.CenterVertically) {
 Box(Modifier.size(52.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Brush.linearGradient(listOf(Color(colors[index]),Color(0xFF263D55)))),contentAlignment=Alignment.Center) {
 Text(name.take(1),fontSize=23.sp,fontWeight=FontWeight.Bold,color=Color.White)
 }
 Spacer(Modifier.width(12.dp))
 Column(Modifier.weight(1f)) {
 Text(name,fontSize=17.sp,fontWeight=FontWeight.SemiBold,color=Color.White,maxLines=1,overflow=TextOverflow.Ellipsis)
 Spacer(Modifier.height(4.dp))
 Text(if(draft.isNotBlank()) "Черновик: $draft" else latest ?: listOf("Привет! Как дела?","Отправила фотографии","Новый проект","Обновление готово","Обсуждение")[index],fontSize=13.sp,color=if(draft.isNotBlank()) Color(0xFF9DCBFF) else Color(0xFFB8CADC),maxLines=1,overflow=TextOverflow.Ellipsis)
 }
 Column(horizontalAlignment=Alignment.End) {
 Text(if(latest != null) "Локально" else listOf("12:48","11:20","10:05","Вчера","Вчера")[index],fontSize=11.sp,color=Color(0xFFB8CADC))
 if(index<2 && latest == null) Box(Modifier.padding(top=6.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(0xFF447FC1)).padding(horizontal=8.dp,vertical=3.dp)){Text(if(index==0)"3" else "1",fontSize=12.sp,color=Color.White)}
 }
 }
}

@Composable private fun ColumnScope.Conversation(contact: String, messages: List<String>, draft: String, onDraft: (String)->Unit, onProfile: ()->Unit, onSend: ()->Unit) {
 Glass(contact+"  •  Профиль"){onProfile()}
 Text("Локальная переписка · сообщения не отправляются в Telegram",color=Color(0xFFB8CADC),fontSize=12.sp)
 val scroll = rememberLazyListState()
 LaunchedEffect(contact, messages.lastOrNull(), messages.size) { if(messages.isNotEmpty()) scroll.scrollToItem(messages.lastIndex) }
 LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=scroll,verticalArrangement=Arrangement.spacedBy(10.dp)) {
 itemsIndexed(messages) { index, item ->
  val outgoing = index != 0
  Box(Modifier.fillMaxWidth(),contentAlignment=if(outgoing) Alignment.CenterEnd else Alignment.CenterStart) {
   Column(Modifier.widthIn(max=280.dp).clip(glass).liquidGlass().glassLighting().then(if(outgoing) Modifier.background(Color(0x334A91D5)) else Modifier).padding(14.dp)) {
    Text(item,color=Color.White,fontSize=16.sp)
    Text(if(outgoing) "Локально" else "Демо",fontSize=10.sp,color=Color(0xFFB8CADC),modifier=Modifier.align(Alignment.End))
   }
  }
 }
 }
 Row(Modifier.fillMaxWidth().clip(glass).liquidGlass().glassLighting().padding(10.dp),verticalAlignment=Alignment.CenterVertically) {
  OutlinedTextField(draft,{onDraft(it.take(4000))},placeholder={Text("Локальное сообщение")},modifier=Modifier.weight(1f),maxLines=4,shape=glass)
  Spacer(Modifier.width(8.dp))
  Button(onClick=onSend,enabled=draft.isNotBlank(),contentPadding=PaddingValues(12.dp),shape=androidx.compose.foundation.shape.CircleShape){Text("Отпр.",fontSize=13.sp)}
 }
}

@Composable private fun VaultScreen() {
 val context = LocalContext.current
 val vault = remember { PrivateVault(context.applicationContext) }
 var note by remember { mutableStateOf("") }
 var status by remember { mutableStateOf("Хранилище закрыто") }
 var opened by remember { mutableStateOf(false) }
 val activity = context as android.app.Activity
 var pending by remember { mutableStateOf<android.os.CancellationSignal?>(null) }
 DisposableEffect(activity) {
  activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
  val owner = activity as androidx.lifecycle.LifecycleOwner
  val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
   if(event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
    val signal=pending; pending=null; signal?.cancel()
    note = ""; opened = false; status = "Хранилище автоматически закрыто"
   }
  }
  owner.lifecycle.addObserver(observer)
  onDispose {
   val signal=pending; pending=null; signal?.cancel()
   owner.lifecycle.removeObserver(observer)
   NexusPrivacy(activity).applyWindowProtection(activity)
  }
 }
 Text("Локальные заметки • AES-256-GCM",color=Color.White)
 Text("Для открытия требуется биометрия или системный PIN-код.",color=Color.LightGray)
 if(!opened) Glass("Открыть заметку") {
  if(pending != null) return@Glass
  val manager = activity.getSystemService(android.hardware.biometrics.BiometricManager::class.java)
  val authenticators = android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG or android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
  if(manager.canAuthenticate(authenticators) != android.hardware.biometrics.BiometricManager.BIOMETRIC_SUCCESS) {
   status="Настройте блокировку экрана в Android"
  } else {
   val signal=android.os.CancellationSignal()
   pending=signal
   android.hardware.biometrics.BiometricPrompt.Builder(activity)
    .setTitle("Private Vault")
    .setSubtitle("Подтвердите личность")
    .setAllowedAuthenticators(authenticators)
    .build().authenticate(signal, activity.mainExecutor,
     object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
      override fun onAuthenticationSucceeded(result: android.hardware.biometrics.BiometricPrompt.AuthenticationResult) {
       if(pending !== signal) return
       pending=null
       if (!(activity as androidx.lifecycle.LifecycleOwner).lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return
       try { note=vault.read(); opened=true; status="Заметка открыта" } catch(e:Exception) { status="Не удалось прочитать хранилище" }
      }
      override fun onAuthenticationError(errorCode:Int, errString:CharSequence) { if(pending === signal) { pending=null; status="Доступ не подтверждён" } }
     })
  }
 } else {
  OutlinedTextField(note,{note=it},modifier=Modifier.fillMaxWidth(),label={Text("Приватная заметка")},minLines=5)
  Glass("Сохранить и закрыть") { try { vault.save(note); note=""; opened=false; status="Заметка зашифрована и сохранена" } catch(e:Exception) { status="Ошибка сохранения" } }
  Glass("Закрыть без сохранения") { note=""; opened=false; status="Хранилище закрыто" }
 }
 Text(status,color=Color.LightGray)
}

@Composable private fun GhostSettings() {
 val context = LocalContext.current
 val prefs = remember { context.getSharedPreferences("nexus_ghost", android.content.Context.MODE_PRIVATE) }
 Text("Локальные настройки конфиденциальности",color=Color.White)
 listOf("hide_preview" to "Скрывать текст уведомлений", "hide_sender" to "Скрывать имя отправителя", "manual_read" to "Подтверждать прочтение вручную", "hide_typing" to "Не отправлять индикатор набора").forEach { (key,label) ->
  var enabled by remember(key) { mutableStateOf(prefs.getBoolean(key,true)) }
  Row(Modifier.fillMaxWidth().clip(glass).liquidGlass().glassLighting().padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
   Column(Modifier.weight(1f)) { Text(label,color=Color.White); Text("Ожидает подключения Telegram",color=Color.LightGray,fontSize=12.sp) }
   Switch(checked=enabled,onCheckedChange={enabled=it;prefs.edit().putBoolean(key,it).apply()})
  }
 }
 Text("Настройки сохраняются локально. Пока Telegram не подключён, они не изменяют сетевую активность или уведомления.",color=Color.LightGray)
}

@Composable private fun PrimeCommand(navigate: (Int)->Unit) {
 var query by remember { mutableStateOf("") }
 var feedback by remember { mutableStateOf("") }
 Text("Локальный центр управления",color=Color.White)
 OutlinedTextField(query,{query=it},label={Text("Введите команду")},modifier=Modifier.fillMaxWidth())
 val commands = listOf("Включить защиту экрана" to 6,"Открыть приватные заметки" to 7,"Настроить Ghost Mode" to 8,"Изменить оформление" to 9,"Найти сообщения" to 11)
 Glass("Выполнить") {
  val q=query.trim().lowercase(java.util.Locale.ROOT)
  val target=when {
   q in listOf("включить защиту экрана","включи защиту экрана","включи защиту от скриншотов")->6
   q in listOf("открыть приватные заметки","открой хранилище","private vault")->7
   q in listOf("настроить ghost mode","ghost mode")->8
   q in listOf("изменить оформление","открой темы","темы")->9
   q in listOf("найти сообщения","поиск сообщений","prime memory")->11
   else -> null
  }
  if(target!=null) navigate(target) else feedback="Команда не распознана. Выберите доступное действие ниже."
 }
 commands.forEach { (label,target) -> Glass(label){navigate(target)} }
 Text(feedback,color=Color.LightGray)
 Text("Офлайн-команды. ИИ и Telegram пока не подключены.",color=Color.LightGray)
}

@Composable private fun MemoryScreen(messages: List<String>) {
 var query by remember { mutableStateOf("") }
 val hits = remember(query,messages) { PrimeMemory.search(query,messages) }
 Text("Поиск по локальным демонстрационным сообщениям",color=Color.LightGray)
 OutlinedTextField(query,{query=it.take(500)},label={Text("Что найти?")},modifier=Modifier.fillMaxWidth())
 Text("Найдено: ${hits.size}",color=Color.White)
 hits.forEach { hit -> Text(hit.text,modifier=Modifier.fillMaxWidth().clip(glass).liquidGlass().padding(16.dp),color=Color.White) }
 Text("Поиск по словам, без нейросети и передачи данных в интернет.",color=Color.LightGray)
}

@Composable private fun RadarScreen(messages: List<String>) {
 val signals = remember(messages) { PrimeRadar.scan(messages) }
 Text("Важные сигналы • локальный анализ",color=Color.White)
 Text("Найдено: ${signals.size}",color=Color.LightGray)
 signals.forEach { signal ->
  Column(Modifier.fillMaxWidth().clip(glass).liquidGlass().padding(16.dp)) {
   Text(signal.reasons.joinToString(" • "),color=Color(0xFFB8D5FF),fontSize=12.sp)
   Text(signal.message,color=Color.White)
   Text("Приоритет: ${signal.priority}",color=Color.LightGray,fontSize=12.sp)
  }
 }
 Text("Эвристический анализ демонстрационных сообщений. Возможны ошибки.",color=Color.LightGray)
}

@Composable private fun GuardianScreen() {
 var input by remember { mutableStateOf("") }
 val reports = remember(input) { PrimeGuardian.inspect(input) }
 Text("Проверка ссылок без сетевых запросов",color=Color.White)
 OutlinedTextField(input,{input=it.take(8000)},label={Text("Вставьте сообщение или ссылку")},modifier=Modifier.fillMaxWidth())
 reports.forEach { report ->
  Column(Modifier.fillMaxWidth().clip(glass).liquidGlass().padding(16.dp)) {
   Text(report.link,color=Color.White)
   Text(if(report.warnings.isEmpty()) "Явных признаков не найдено. Безопасность не подтверждена." else report.warnings.joinToString("\n"),color=Color.LightGray)
  }
 }
 Text("Проверяются только признаки в адресе. Содержимое сайтов и репутация доменов не проверяются.",color=Color.LightGray)
}

@Composable private fun NexusGraph(messages: List<String>) {
 val topics = remember(messages) {
  messages.flatMap { message -> Regex("[\\p{L}]{4,}").findAll(message.lowercase(java.util.Locale.ROOT)).map { it.value }.distinct().toList() }
   .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(8)
 }
 var selected by remember { mutableStateOf<String?>(null) }
 Text("Карта общих слов в локальных сообщениях",color=Color.White)
 BoxWithConstraints(Modifier.fillMaxWidth().height(300.dp).clip(glass).liquidGlass()) {
  val w=maxWidth.value
  val h=maxHeight.value
  Canvas(Modifier.fillMaxSize()) {
   topics.forEachIndexed { i,_ ->
    val angle=2.0*Math.PI*i/topics.size
    drawLine(Color(0xFF80AADD),center,androidx.compose.ui.geometry.Offset(center.x+(size.width/2-48.dp.toPx())*kotlin.math.cos(angle).toFloat(),center.y+(size.height/2-24.dp.toPx())*kotlin.math.sin(angle).toFloat()),strokeWidth=2.dp.toPx())
   }
  }
  Box(Modifier.align(Alignment.Center).clip(glass).background(Color(0xFF315579)).padding(12.dp)){Text("Память",color=Color.White)}
  topics.forEachIndexed { i,topic ->
   val angle=2.0*Math.PI*i/topics.size
   Box(Modifier.offset(x=(w/2-44+(w/2-48)*kotlin.math.cos(angle).toFloat()).dp,y=(h/2-20+(h/2-24)*kotlin.math.sin(angle).toFloat()).dp).width(88.dp).clip(glass).background(if(selected==topic.key) Color(0xFF527FAF) else Color(0xFF203A55)).clickable { selected=topic.key }.padding(8.dp),contentAlignment=Alignment.Center) { Text(topic.key.take(14),color=Color.White,fontSize=11.sp,maxLines=1) }
  }
 }
 selected?.let { term ->
  Text("Связанные сообщения: "+term,color=Color.White)
  PrimeMemory.search(term,messages).forEach { hit -> Text(hit.text,color=Color.LightGray) }
 }
 Text("Связи по общим словам, не семантический анализ.",color=Color.LightGray)
}

@Composable private fun AgentScreen(messages: List<String>) {
 val context=LocalContext.current
 val prefs=remember { context.getSharedPreferences("prime_agent_tasks",android.content.Context.MODE_PRIVATE) }
 var tasks by remember { mutableStateOf(prefs.getStringSet("tasks",emptySet())?.toSet() ?: emptySet()) }
 var done by remember { mutableStateOf(prefs.getStringSet("done",emptySet())?.toSet() ?: emptySet()) }
 val suggestions=remember(messages) { PrimeRadar.scan(messages).filter { it.reasons.contains("Возможная задача") || it.reasons.contains("Возможный срок") }.map { it.message }.distinct() }
 Text("Предложения задач",color=Color.White)
 suggestions.filterNot { it in tasks }.forEach { suggestion ->
  Glass("Добавить: "+suggestion) { tasks=tasks+suggestion; prefs.edit().putStringSet("tasks",tasks).apply() }
 }
 Text("Мои задачи • ${tasks.count { it !in done }} активных",color=Color.White)
 tasks.sorted().forEach { task ->
  Row(Modifier.fillMaxWidth().clip(glass).liquidGlass().padding(12.dp),verticalAlignment=Alignment.CenterVertically) {
   Checkbox(checked=task in done,onCheckedChange={ checked -> done=if(checked) done+task else done-task; prefs.edit().putStringSet("done",done).apply() })
   Text(task,color=Color.White,modifier=Modifier.weight(1f))
   TextButton(onClick={tasks=tasks-task;done=done-task;prefs.edit().putStringSet("tasks",tasks).putStringSet("done",done).apply()}) { Text("Удалить") }
  }
 }
 Text("Локальные задачи сохраняются без шифрования в закрытых настройках приложения. Анализ по правилам, без ИИ.",color=Color.LightGray)
}

@Composable private fun FlowScreen(messages: List<String>) {
 val context=LocalContext.current
 val prefs=remember { context.getSharedPreferences("prime_flow",android.content.Context.MODE_PRIVATE) }
 var rules by remember { mutableStateOf(prefs.getStringSet("rules",emptySet())?.toSet() ?: emptySet()) }
 var draft by remember { mutableStateOf("") }
 Text("Правила локальной фильтрации",color=Color.White)
 OutlinedTextField(draft,{draft=it.take(120)},label={Text("Ключевое слово или фраза")},modifier=Modifier.fillMaxWidth())
 Button(enabled=draft.isNotBlank(),onClick={
  rules=rules+draft.trim();prefs.edit().putStringSet("rules",rules).apply();draft=""
 }) { Text("Создать правило") }
 rules.sorted().forEach { rule ->
  val matches=messages.filter { it.contains(rule,ignoreCase=true) }
  Column(Modifier.fillMaxWidth().clip(glass).liquidGlass().padding(16.dp)) {
   Text("Если сообщение содержит: "+rule,color=Color.White)
   Text("Действие: выделить в подборку",color=Color.LightGray)
   Text("Совпадений: ${matches.size}",color=Color.White)
   matches.forEach { Text(it,color=Color.LightGray) }
   TextButton(onClick={rules=rules-rule;prefs.edit().putStringSet("rules",rules).apply()}) { Text("Удалить правило") }
  }
 }
 Text("Правила применяются к текущим демо-сообщениям при открытии экрана. Фоновые действия и отправка сообщений не выполняются.",color=Color.LightGray)
}
