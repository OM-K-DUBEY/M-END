package com.example.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class NetworkStatus(
    val hasTransport: Boolean = false,
    val isValidated: Boolean = false,
    val transportLabel: String = "Offline",
    val serviceReachable: Boolean? = null,
    val statusDetail: String = "Checking connectivity..."
)

class ConnectivityObserver(private val context: Context) {

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val probeClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .build()

    fun observeStatus(): Flow<NetworkStatus> = callbackFlow {
        val emitCurrent = {
            trySend(currentNetworkStatus())
        }

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                emitCurrent()
            }

            override fun onLost(network: Network) {
                emitCurrent()
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities
            ) {
                emitCurrent()
            }
        }

        emitCurrent()
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        try {
            connectivityManager.registerNetworkCallback(request, callback)
        } catch (_: Exception) {
            emitCurrent()
        }

        awaitClose {
            try {
                connectivityManager.unregisterNetworkCallback(callback)
            } catch (_: Exception) {
            }
        }
    }.distinctUntilChanged()

    fun currentNetworkStatus(): NetworkStatus {
        val activeNetwork = connectivityManager.activeNetwork
            ?: return NetworkStatus(
                hasTransport = false,
                isValidated = false,
                transportLabel = "Offline",
                statusDetail = "No active network interface. Local workspace & Security Lab remain available."
            )
        val caps = connectivityManager.getNetworkCapabilities(activeNetwork)
            ?: return NetworkStatus(
                hasTransport = false,
                isValidated = false,
                transportLabel = "Offline",
                statusDetail = "Network capabilities unavailable."
            )
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val label = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "Connected"
        }
        val detail = when {
            !hasInternet -> "Connected to $label without internet capability."
            validated -> "$label online • Internet validated"
            else -> "$label connected • Validating internet reachability..."
        }
        return NetworkStatus(
            hasTransport = hasInternet,
            isValidated = validated,
            transportLabel = label,
            statusDetail = detail
        )
    }

    /**
     * Distinguishes local Wi-Fi/Cellular connection from actual HTTPS service reachability.
     */
    suspend fun probeServiceReachability(url: String = "https://api.github.com/zen"): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(url)
                    .head()
                    .build()
                probeClient.newCall(request).execute().use { response ->
                    response.code in 200..499
                }
            } catch (_: Exception) {
                false
            }
        }
}
