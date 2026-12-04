package app.n_zik.android.core.security.potoken

class PoTokenException(message: String) : Exception(message)

// to be thrown if the WebView provided by the system is broken
class BadWebViewException(message: String) : Exception(message)

fun buildExceptionForJsError(error: String): Exception {
    return if (error.contains("SyntaxError"))
        BadWebViewException("PoToken WebView does not support the initialization script")
    else
        PoTokenException("PoToken WebView JavaScript initialization failed")
}
