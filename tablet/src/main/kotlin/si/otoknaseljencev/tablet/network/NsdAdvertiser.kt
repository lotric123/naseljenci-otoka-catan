package si.otoknaseljencev.tablet.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class NsdAdvertiser(context: Context) {

    companion object {
        const val SERVICE_TYPE = "_catanboard._tcp."
        const val SERVICE_NAME = "OtokNaseljencev"
    }

    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private var registrationListener: NsdManager.RegistrationListener? = null

    private val _status = MutableStateFlow("Pripravljam NSD objavo…")
    val status: StateFlow<String> = _status.asStateFlow()

    fun start(port: Int) {
        stop()
        val serviceInfo = NsdServiceInfo().apply {
            serviceName = SERVICE_NAME
            serviceType = SERVICE_TYPE
            setPort(port)
        }

        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {
                _status.value = "Omrežna storitev objavljena (${info.serviceName})"
            }

            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                _status.value = "Objava NSD ni uspela (koda $errorCode)"
            }

            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
                _status.value = "Omrežna storitev ustavljena"
            }

            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                _status.value = "Odjava NSD ni uspela (koda $errorCode)"
            }
        }
        registrationListener = listener
        try {
            nsdManager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: Exception) {
            _status.value = "Napaka NSD: ${e.message ?: "neznano"}"
        }
    }

    fun stop() {
        val listener = registrationListener ?: return
        registrationListener = null
        try {
            nsdManager.unregisterService(listener)
        } catch (_: Exception) {
        }
    }
}
