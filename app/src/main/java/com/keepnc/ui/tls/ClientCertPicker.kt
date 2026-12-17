package com.keepnc.ui.tls

import android.app.Activity
import android.security.KeyChain
import androidx.core.net.toUri

/**
 * Opens the system dialog listing certificates installed under
 * "VPN & app user certificates". Choosing one also grants this app access to its private key;
 * without that grant the key cannot be read, so this dialog is the only way to select one.
 */
object ClientCertPicker {

    /**
     * @param serverUrl shown by the system dialog as the server asking for the certificate (optional)
     * @param currentAlias pre-selected in the dialog
     * @param onPicked called with the chosen alias on an arbitrary (binder) thread;
     *   not called when the user cancels
     */
    fun pick(
        activity: Activity,
        serverUrl: String?,
        currentAlias: String?,
        onPicked: (String) -> Unit
    ) {
        val serverUri = serverUrl?.trim()
            ?.takeIf { it.startsWith("https://", ignoreCase = true) }
            ?.toUri()
        KeyChain.choosePrivateKeyAlias(
            activity,
            { alias -> if (alias != null) onPicked(alias) },
            null, // any key type
            null, // any issuer
            serverUri,
            currentAlias
        )
    }
}
