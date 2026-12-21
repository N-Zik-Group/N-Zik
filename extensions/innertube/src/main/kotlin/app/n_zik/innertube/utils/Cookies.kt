@file:JvmName("UtilsKt")
@file:JvmMultifileClass

package app.n_zik.innertube.utils

fun parseCookieString(cookie: String): Map<String, String> =
    cookie.split("; ")
        .filter { it.isNotEmpty() }
        .mapNotNull { part ->
            val splitIndex = part.indexOf('=')
            if (splitIndex == -1) null
            else part.substring(0, splitIndex).trim() to part.substring(splitIndex + 1).trim()
        }
        .toMap()
