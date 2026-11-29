package app.nexus.messenger

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

class MainActivity : ComponentActivity() {
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  enableEdgeToEdge()
  setContent { MaterialTheme(colorScheme = darkColorScheme()) { Nexus() } }
 }
}
private val glass = RoundedCornerShape(24.dp)
@Composable fun Glass(label: String, action: () -> Unit) {
 Box(Modifier.fillMaxWidth().clip(glass).background(Brush.verticalGradient(listOf(Color(0x668CB5DC),Color(0x224C7199)))).border(1.dp,Color(0x668FBCDF),glass).clickable(onClick=action).padding(18.dp)) { Text(label,color=Color.White,fontSize=17.sp) }
}
@Composable fun Nexus() {
 var screen by remember { mutableStateOf(0) }
 var phone by remember { mutableStateOf("") }
 var message by remember { mutableStateOf("") }
 var contact by remember { mutableStateOf("Алексей") }
 val messages = remember { mutableStateListOf("Привет! Готов посмотреть сборку?") }
 Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFF52799F),Color(0xFF173653),Color(0xFF091725)),radius=1100f))) {
 Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(18.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
 if(screen != 0) Glass("‹   Назад") { screen = if(screen==4) 3 else if(screen==3 || screen==5) 2 else 0 }
 Text(listOf("NEXUS Messenger","Вход в Telegram","Telegram","Переписка","Профиль","Настройки")[screen],fontSize=30.sp,fontWeight=FontWeight.SemiBold,color=Color.White)
 when(screen) {
 0 -> { Spacer(Modifier.height(90.dp)); Text("Быстрый и удобный мессенджер",color=Color.White); Glass("Войти"){screen=1}; Glass("Посмотреть демо"){screen=2} }
 1 -> { Text("Введите номер телефона",color=Color.White); OutlinedTextField(phone,{phone=it},label={Text("Номер телефона")},modifier=Modifier.fillMaxWidth()); Text("Авторизация пока не подключена. Не вводите реальные данные.",color=Color.LightGray); Glass("Открыть демонстрацию"){screen=2} }
 2 -> { Text("Демонстрационные чаты",color=Color.LightGray); Glass("Настройки"){screen=5}; Text("Все     Личные     Каналы     Боты",color=Color.White); listOf("Алексей","Даша","Разработка игр","Проекты","Нейросети / AI").forEach { name -> Glass(name+"\nДемонстрационная переписка"){contact=name;screen=3} } }
 3 -> { Glass(contact+" • Профиль"){screen=4}; messages.forEach { Text(it,modifier=Modifier.clip(glass).background(Color(0x665C8AB5)).padding(14.dp),color=Color.White) }; OutlinedTextField(message,{message=it},label={Text("Сообщение")},modifier=Modifier.fillMaxWidth()); Glass("Отправить локально"){if(message.isNotBlank()){messages.add(message);message=""}} }
 4 -> { Text(contact,fontSize=26.sp,color=Color.White); Glass("Написать"){screen=3}; Text("Демонстрационный профиль",color=Color.LightGray) }
 5 -> { listOf("Аккаунт","Конфиденциальность","Уведомления","Данные и память","Оформление","Язык: Русский").forEach { Text(it,modifier=Modifier.fillMaxWidth().clip(glass).background(Color(0x335C8AB5)).padding(18.dp),color=Color.White) }; Text("NEXUS 0.1 • Неофициальный клиент • Прототип",color=Color.LightGray) }
 }
 }
 }
}
