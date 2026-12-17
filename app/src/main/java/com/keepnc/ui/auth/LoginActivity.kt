package com.keepnc.ui.auth

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.snackbar.Snackbar
import com.keepnc.R
import com.keepnc.data.tls.ClientCertManager
import com.keepnc.databinding.ActivityLoginBinding
import com.keepnc.ui.MainActivity
import com.keepnc.ui.tls.ClientCertPicker
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Entry point for authentication.
 *
 * If the user is already logged in, skip straight to [MainActivity].
 * Otherwise, show a server URL field and launch Login Flow v2 in a Custom Tab.
 *
 * Features:
 * - Active background polling that survives temporary network drop or app hiding
 * - Instant poll wake-up on [onResume] when returning from the browser
 * - Nextcloud deep link handling (`nc://login/...`)
 * - Manual fallback buttons (Check authorization, Reopen browser, Cancel)
 */
@AndroidEntryPoint
class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding
    private val viewModel: LoginViewModel by viewModels()

    @Inject
    lateinit var clientCertManager: ClientCertManager

    /** Tracks the last opened URL to prevent re-opening Custom Tabs on every lifecycle resume. */
    private var lastLaunchedLoginUrl: String? = null

    /** Whether the "Advanced options" card is expanded (survives rotation). */
    private var advancedExpanded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // If already authenticated, go directly to the main screen
        if (viewModel.isLoggedIn()) {
            startMainActivity()
            return
        }

        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Expand advanced options when restoring, or when a certificate is already configured
        advancedExpanded = savedInstanceState?.getBoolean(KEY_ADVANCED_EXPANDED)
            ?: (clientCertManager.getSelectedAlias() != null)
        updateAdvancedVisibility()

        setupClickListeners()
        observeLoginState()
        observeClientCert()

        handleDeepLinkIntent(intent)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLinkIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.onActivityResumed()
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        val dataString = intent?.dataString
        if (!dataString.isNullOrBlank() && dataString.startsWith("nc://login", ignoreCase = true)) {
            viewModel.handleDeepLink(dataString)
        }
    }

    private fun setupClickListeners() {
        binding.btnLogin.setOnClickListener {
            val url = binding.etServerUrl.text?.toString()?.trim() ?: ""
            viewModel.startLoginFlow(url)
        }

        binding.btnCheckAuth.setOnClickListener {
            viewModel.checkAuthorizationNow()
        }

        binding.btnReopenBrowser.setOnClickListener {
            lastLaunchedLoginUrl?.let { url ->
                openInCustomTab(url)
            }
        }

        binding.btnAdvanced.setOnClickListener {
            advancedExpanded = !advancedExpanded
            updateAdvancedVisibility()
        }

        binding.btnClientCertChoose.setOnClickListener {
            ClientCertPicker.pick(
                activity = this,
                serverUrl = binding.etServerUrl.text?.toString(),
                currentAlias = clientCertManager.getSelectedAlias()
            ) { alias ->
                clientCertManager.setSelectedAliasAsync(alias)
            }
        }

        binding.btnClientCertRemove.setOnClickListener {
            clientCertManager.setSelectedAliasAsync(null)
            Snackbar.make(binding.root, R.string.client_cert_removed, Snackbar.LENGTH_SHORT).show()
        }

        binding.btnCancelLogin.setOnClickListener {
            lastLaunchedLoginUrl = null
            viewModel.cancelLoginFlow()
        }
    }

    private fun observeLoginState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.loginState.collect { state ->
                    handleLoginState(state)
                }
            }
        }
    }

    private fun handleLoginState(state: LoginState) {
        // Reset visibility to base defaults
        binding.progressBar.visibility = View.GONE
        binding.tvStatus.visibility = View.GONE
        binding.layoutWaitingActions.visibility = View.GONE
        binding.tilServerUrl.isEnabled = true
        binding.btnLogin.visibility = View.VISIBLE
        binding.btnLogin.isEnabled = true
        setClientCertControlsEnabled(true)

        when (state) {
            is LoginState.Idle -> {
                lastLaunchedLoginUrl = null
            }

            is LoginState.Loading -> {
                binding.progressBar.visibility = View.VISIBLE
                binding.tilServerUrl.isEnabled = false
                binding.btnLogin.isEnabled = false
                setClientCertControlsEnabled(false)
            }

            is LoginState.WaitingForAuthorization -> {
                binding.tvStatus.visibility = View.VISIBLE
                binding.tvStatus.text = getString(R.string.login_waiting)
                binding.progressBar.visibility = View.VISIBLE
                binding.layoutWaitingActions.visibility = View.VISIBLE
                binding.tilServerUrl.isEnabled = false
                binding.btnLogin.visibility = View.GONE
                setClientCertControlsEnabled(false)

                // Only launch Custom Tab once per URL to avoid re-opening on every resume
                if (lastLaunchedLoginUrl != state.loginUrl) {
                    lastLaunchedLoginUrl = state.loginUrl
                    openInCustomTab(state.loginUrl)
                }
            }

            is LoginState.Success -> {
                lastLaunchedLoginUrl = null
                startMainActivity()
            }

            is LoginState.Error -> {
                lastLaunchedLoginUrl = null
                val text = if (state.messageRes != null) {
                    getString(state.messageRes, *state.formatArgs.toTypedArray())
                } else {
                    state.message ?: getString(R.string.error_generic)
                }
                // Errors can be multi-sentence hints (e.g. client certificate): give them room and time
                Snackbar.make(binding.root, text, ERROR_SNACKBAR_DURATION_MS)
                    .setTextMaxLines(6)
                    .show()
            }
        }
    }

    private fun observeClientCert() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                clientCertManager.selectedAlias.collect { alias ->
                    binding.tvClientCertValue.text = alias ?: getString(R.string.client_cert_login_hint)
                    binding.btnClientCertChoose.setText(
                        if (alias != null) R.string.client_cert_change else R.string.client_cert_choose
                    )
                    binding.btnClientCertRemove.visibility = if (alias != null) View.VISIBLE else View.GONE
                }
            }
        }
    }

    private fun updateAdvancedVisibility() {
        binding.layoutClientCert.visibility = if (advancedExpanded) View.VISIBLE else View.GONE
        binding.btnAdvanced.setText(
            if (advancedExpanded) R.string.login_advanced_hide else R.string.login_advanced_show
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_ADVANCED_EXPANDED, advancedExpanded)
    }

    private fun openInCustomTab(url: String) {
        CustomTabsIntent.Builder()
            .setShowTitle(true)
            .build()
            .launchUrl(this, url.toUri())
    }

    /** The certificate must not change while a login flow is running. */
    private fun setClientCertControlsEnabled(enabled: Boolean) {
        binding.btnClientCertChoose.isEnabled = enabled
        binding.btnClientCertRemove.isEnabled = enabled
    }

    private fun startMainActivity() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private companion object {
        const val KEY_ADVANCED_EXPANDED = "login_advanced_expanded"
        const val ERROR_SNACKBAR_DURATION_MS = 8_000
    }
}
