from pathlib import Path
p = Path("android/app/build.gradle.kts")
s = p.read_text()
assert "minSdk = flutter.minSdkVersion" in s
p.write_text(s.replace("minSdk = flutter.minSdkVersion", "minSdk = 31"))
p = Path("android/app/src/main/AndroidManifest.xml")
s = p.read_text().replace('android:label="nexsus_prime"', 'android:label="Nexsus prime"')
s = s.replace("<application", '<application android:allowBackup="false"')
p.write_text(s)
p = Path("android/app/src/main/kotlin/app/nexus/nexsus_prime/MainActivity.kt")
p.write_text("""package app.nexus.nexsus_prime
import app.nexus.messenger.PrimeMemory
import app.nexus.messenger.PrimeRadar
import app.nexus.messenger.PrimeGuardian
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import android.view.WindowManager
class MainActivity : FlutterActivity() {
 override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
  super.configureFlutterEngine(flutterEngine)
  val prefs = getSharedPreferences("privacy", MODE_PRIVATE)
  fun applySecure(value: Boolean) {
   if(value) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
   else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
  }
  applySecure(prefs.getBoolean("secure", false))
  MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "nexsus/prime").setMethodCallHandler { call, result ->
   val messages = call.argument<List<String>>("messages").orEmpty().takeLast(1000)
   val query = call.argument<String>("query").orEmpty().take(8000)
   when(call.method) {
    "loadItems" -> { val kind=call.argument<String>("kind"); if(kind in listOf("tasks","done","rules")) result.success(prefs.getStringSet("prime_"+kind,emptySet())?.toList().orEmpty()) else result.error("ARGUMENT","Invalid kind",null) }
    "saveItems" -> { val kind=call.argument<String>("kind"); if(kind in listOf("tasks","done","rules")) { prefs.edit().putStringSet("prime_"+kind,call.argument<List<String>>("items").orEmpty().take(500).map { it.take(4000) }.toSet()).apply(); result.success(true) } else result.error("ARGUMENT","Invalid kind",null) }
    "tasks" -> result.success(PrimeRadar.scan(messages).filter { it.reasons.any { reason -> reason == "Возможная задача" || reason == "Возможный срок" } }.map { it.message }.distinct())
    "memory" -> result.success(PrimeMemory.search(query,messages).map { it.text })
    "radar" -> result.success(PrimeRadar.scan(messages).map { it.reasons.joinToString(" • ") + ": " + it.message })
    "guardian" -> result.success(PrimeGuardian.inspect(query).map { it.link + ": " + it.warnings.ifEmpty { listOf("Безопасность не подтверждена") }.joinToString("; ") })
    else -> result.notImplemented()
   }
  }
  MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "nexsus/privacy").setMethodCallHandler { call, result ->
   when(call.method) {
    "getSecure" -> result.success(prefs.getBoolean("secure", false))
    "setSecure" -> {
     val enabled = call.argument<Boolean>("enabled")
     if(enabled == null) result.error("ARGUMENT", "Missing enabled", null)
     else { applySecure(enabled); prefs.edit().putBoolean("secure",enabled).apply(); result.success(true) }
    }
    else -> result.notImplemented()
   }
  }
 }
}
""")

from shutil import copy2
source = Path("../app/src/main/java/app/nexus/messenger")
target = Path("android/app/src/main/kotlin/app/nexus/messenger")
target.mkdir(parents=True, exist_ok=True)
for name in ("PrimeMemory.kt", "PrimeRadar.kt", "PrimeGuardian.kt"):
    copy2(source / name, target / name)
