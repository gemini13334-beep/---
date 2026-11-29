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
