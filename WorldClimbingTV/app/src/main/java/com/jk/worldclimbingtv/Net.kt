package com.jk.worldclimbingtv

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

object Net {
    /** True when the Shield has a network with internet (a VPN counts). */
    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** A failure caused by the connection (no route, DNS, timeout) rather than by the stream. */
    fun isConnectionError(error: Throwable?): Boolean =
        generateSequence(error) { t -> t.cause?.takeIf { it !== t } }.take(8).any {
            it is UnknownHostException || it is ConnectException || it is NoRouteToHostException ||
                it is SocketTimeoutException || (it is IOException && it.message?.contains("Unable to resolve host") == true)
        }
}
