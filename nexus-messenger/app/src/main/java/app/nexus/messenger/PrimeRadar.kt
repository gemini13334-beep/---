package app.nexus.messenger

import java.util.Locale

object PrimeRadar {
 data class Signal(val message: String, val reasons: List<String>, val priority: Int)
 fun scan(messages: List<String>): List<Signal> = messages.mapNotNull { message ->
  val text = message.lowercase(Locale.ROOT)
  val reasons = mutableListOf<String>()
  var score = 0
  if (Regex("срочно|немедленно|urgent|asap").containsMatchIn(text)) { reasons.add("Срочность"); score += 4 }
  if (Regex("завтра|сегодня|дедлайн|deadline|tomorrow|\\b[0-2]?\\d:[0-5]\\d\\b").containsMatchIn(text)) { reasons.add("Возможный срок"); score += 3 }
  if (Regex("нужно|не забудь|проверь|please|must").containsMatchIn(text)) { reasons.add("Возможная задача"); score += 2 }
  if ('?' in message) { reasons.add("Вопрос"); score += 1 }
  if (score == 0) null else Signal(message, reasons, score)
 }.sortedByDescending { it.priority }.take(50)
}
