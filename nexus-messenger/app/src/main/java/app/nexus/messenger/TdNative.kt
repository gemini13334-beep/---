package app.nexus.messenger

internal object TdNative {
    val available: Boolean by lazy {
        try {
            System.loadLibrary("nexus_td")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    external fun createClientId(): Int
    external fun send(clientId: Int, request: String)
    external fun receive(timeoutSeconds: Double): String?
    external fun execute(request: String): String?
}
