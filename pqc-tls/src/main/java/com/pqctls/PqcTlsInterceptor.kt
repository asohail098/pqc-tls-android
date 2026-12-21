package com.pqctls

import okhttp3.Interceptor
import okhttp3.Response
import javax.net.ssl.SSLSocket

/** Records the key exchange of each OkHttp connection. Changes nothing in the request or the response. */
internal class PqcTlsInterceptor(private val observer: TlsObserver) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val socket = chain.connection()?.socket() as? SSLSocket
        if (socket != null) observer.observe(socket, request.url.host, HostStatus.Source.OKHTTP)
        return chain.proceed(request)
    }
}
