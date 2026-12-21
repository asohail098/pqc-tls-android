package com.pqctls

import java.net.InetAddress
import java.net.Socket
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Hands out the delegate's own sockets unchanged and only adds a handshake listener to each.
 *
 * The sockets are not wrapped on purpose: `HttpsURLConnection` sets SNI and ALPN on the real Conscrypt socket
 * through reflection, which a wrapper class would silently break.
 */
internal class ObservingSSLSocketFactory(
    private val delegate: SSLSocketFactory,
    private val observer: TlsObserver,
) : SSLSocketFactory() {
    override fun getDefaultCipherSuites(): Array<String> = delegate.defaultCipherSuites

    override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites

    override fun createSocket(s: Socket, host: String, port: Int, autoClose: Boolean): Socket =
        watch(delegate.createSocket(s, host, port, autoClose), host)

    override fun createSocket(): Socket = watch(delegate.createSocket(), null)

    override fun createSocket(host: String, port: Int): Socket = watch(delegate.createSocket(host, port), host)

    override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
        watch(delegate.createSocket(host, port, localHost, localPort), host)

    override fun createSocket(host: InetAddress, port: Int): Socket = watch(delegate.createSocket(host, port), null)

    override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket =
        watch(delegate.createSocket(address, port, localAddress, localPort), null)

    private fun watch(socket: Socket, host: String?): Socket {
        (socket as? SSLSocket)?.addHandshakeCompletedListener { event ->
            observer.observe(event.socket, host, HostStatus.Source.URL_CONNECTION)
        }
        return socket
    }
}
