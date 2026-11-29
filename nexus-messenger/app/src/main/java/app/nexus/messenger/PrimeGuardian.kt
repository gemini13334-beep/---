package app.nexus.messenger

import java.net.URI
import java.util.Locale

object PrimeGuardian {
 data class Report(val link: String, val warnings: List<String>)
 fun inspect(text: String): List<Report> = Regex("https?://[^\\s<>]+", RegexOption.IGNORE_CASE)
  .findAll(text).take(50).map { match ->
   val link = match.value.trimEnd('.', ',', ')', '!')
   val uri = runCatching { URI(link) }.getOrNull()
   val host = uri?.host?.lowercase(Locale.ROOT)
   val warnings = mutableListOf<String>()
   if (uri == null || host == null) warnings.add("Не удалось проверить адрес")
   if (uri?.scheme.equals("http", true)) warnings.add("Незашифрованное соединение")
   if (uri?.rawUserInfo != null) warnings.add("Адрес содержит скрывающие назначение данные")
   if (host != null) {
    if (host.split('.').any { it.startsWith("xn--") }) warnings.add("Интернационализированный домен: проверьте написание")
    if (host.matches(Regex("[0-9.]+")) || host.contains(':')) warnings.add("IP-адрес вместо имени сайта")
    if (host in setOf("bit.ly","tinyurl.com","t.co")) warnings.add("Сокращённая ссылка: назначение неизвестно")
   }
   Report(link, warnings)
  }.toList()
}
