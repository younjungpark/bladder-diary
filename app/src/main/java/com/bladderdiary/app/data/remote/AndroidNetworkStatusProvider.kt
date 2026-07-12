package com.bladderdiary.app.data.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

internal class AndroidNetworkStatusProvider(context: Context) {
    private val connectivityManager = context.applicationContext
        .getSystemService(ConnectivityManager::class.java)

    fun describe(): String = runCatching {
        val network = connectivityManager.activeNetwork
            ?: return@runCatching "active=false"
        val capabilities = connectivityManager.getNetworkCapabilities(network)
            ?: return@runCatching "active=true capabilities=missing"
        val transports = buildList {
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("wifi")
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("cellular")
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("vpn")
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add("ethernet")
        }.ifEmpty { listOf("other") }

        "active=true internet=" +
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) +
            " validated=" +
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) +
            " transport=${transports.joinToString("+")}"
    }.getOrElse { error ->
        "status=unavailable error=${error.safeTypeName()}"
    }
}
