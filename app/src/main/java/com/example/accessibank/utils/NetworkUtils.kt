package com.example.accessibank.utils

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import androidx.annotation.RequiresApi

object NetworkUtils {
    
    /**
     * Check if the device has an active internet connection
     * @param context The application context
     * @return true if internet is available, false otherwise
     */
    fun isInternetAvailable(context: Context): Boolean {
        return try {
            val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val network = connectivityManager.activeNetwork ?: return false
                val networkCapabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
                
                networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            } else {
                @Suppress("DEPRECATION")
                val networkInfo = connectivityManager.activeNetworkInfo
                networkInfo?.isConnected == true && networkInfo.isAvailable
            }
        } catch (e: Exception) {
            android.util.Log.e("NetworkUtils", "Error checking internet connectivity", e)
            false
        }
    }
    
    /**
     * Get a user-friendly message about network connectivity
     * @param context The application context
     * @return A message explaining network status
     */
    fun getNetworkStatusMessage(context: Context): String {
        return if (isInternetAvailable(context)) {
            "Internet connection is available"
        } else {
            "No internet connection. Please check your network settings and try again."
        }
    }
    
    /**
     * Check if the device is connected to WiFi
     * @param context The application context
     * @return true if connected to WiFi, false otherwise
     */
    fun isConnectedToWifi(context: Context): Boolean {
        return try {
            val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val network = connectivityManager.activeNetwork ?: return false
                val networkCapabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
                
                networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            } else {
                @Suppress("DEPRECATION")
                val networkInfo = connectivityManager.activeNetworkInfo
                networkInfo?.type == ConnectivityManager.TYPE_WIFI && networkInfo.isConnected
            }
        } catch (e: Exception) {
            android.util.Log.e("NetworkUtils", "Error checking WiFi connectivity", e)
            false
        }
    }
    
    /**
     * Check if the device is connected to mobile data
     * @param context The application context
     * @return true if connected to mobile data, false otherwise
     */
    fun isConnectedToMobileData(context: Context): Boolean {
        return try {
            val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val network = connectivityManager.activeNetwork ?: return false
                val networkCapabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
                
                networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
            } else {
                @Suppress("DEPRECATION")
                val networkInfo = connectivityManager.activeNetworkInfo
                networkInfo?.type == ConnectivityManager.TYPE_MOBILE && networkInfo.isConnected
            }
        } catch (e: Exception) {
            android.util.Log.e("NetworkUtils", "Error checking mobile data connectivity", e)
            false
        }
    }
}
































