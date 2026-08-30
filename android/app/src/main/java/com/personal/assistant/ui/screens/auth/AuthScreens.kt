package com.personal.assistant.ui.screens.auth

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.hilt.navigation.compose.hiltViewModel
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.personal.assistant.BuildConfig
import com.personal.assistant.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Phase 1 FRIDAY Authentication Screen.
 *
 * Supports:
 *  1. Mobile Number + 6-digit OTP verification (Alternative 1)
 *  2. Google Sign-In via Android Credential Manager (Alternative 2)
 *  3. Email / Password (Fallback for developer / admin testing)
 */
@Composable
fun LoginScreen(
    onLoginSuccess: () -> Unit,
    onNavigateToRegister: () -> Unit,
    viewModel: AuthViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val scrollState = rememberScrollState()

    // Trigger success navigation directly to Home
    LaunchedEffect(uiState) {
        if (uiState is AuthUiState.Success) {
            onLoginSuccess()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(HudBackground)
            .scanLineOverlay()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Spacer(modifier = Modifier.height(24.dp))

            // ── Header: FRIDAY Branding ─────────────────────────────────────────
            Text(
                text = "F.R.I.D.A.Y.",
                style = MaterialTheme.typography.displayLarge,
                color = CyanPrimary,
                fontWeight = FontWeight.Bold,
                letterSpacing = 4.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "YOUR PERSONAL INTELLIGENCE SYSTEM",
                style = MaterialTheme.typography.labelMedium,
                color = CyanBright,
                letterSpacing = 2.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "AUTHENTICATION REQUIRED",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                letterSpacing = 1.5.sp
            )

            Spacer(modifier = Modifier.height(32.dp))

            // ── Error Banner ────────────────────────────────────────────────────
            AnimatedVisibility(
                visible = uiState is AuthUiState.Error,
                enter = slideInVertically() + fadeIn(),
                exit = slideOutVertically() + fadeOut()
            ) {
                if (uiState is AuthUiState.Error) {
                    HudCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 20.dp),
                        borderColor = StatusRed,
                        fillColor = StatusRed.copy(alpha = 0.12f)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = StatusRed,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = (uiState as AuthUiState.Error).message,
                                color = StatusRed,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { viewModel.clearError() },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Dismiss error",
                                    tint = StatusRed,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            // ── Auth Modes: OTP Verification vs Main Choice ────────────────────
            when (val state = uiState) {
                is AuthUiState.OtpSent, is AuthUiState.VerifyingOtp -> {
                    val phone = if (state is AuthUiState.OtpSent) state.phoneNumber else ""
                    val resendAfter = if (state is AuthUiState.OtpSent) state.canResendAfterMs else 0L
                    OtpVerificationForm(
                        phoneNumber = phone,
                        resendAfterMs = resendAfter,
                        isLoading = state is AuthUiState.VerifyingOtp,
                        onVerify = { code -> viewModel.verifyOtp(phone, code) },
                        onResend = { viewModel.requestOtp(phone) },
                        onChangePhone = { viewModel.resetToIdle() }
                    )
                }
                else -> {
                    MainAuthForm(
                        uiState = uiState,
                        onRequestOtp = { phone -> viewModel.requestOtp(phone) },
                        onGoogleSignInStarted = { viewModel.onGoogleSignInStarted() },
                        onGoogleTokenReceived = { token -> viewModel.loginWithGoogle(token) },
                        onEmailLogin = { email, pass -> viewModel.login(email, pass) },
                        onNavigateToRegister = onNavigateToRegister,
                        onResetState = { viewModel.resetToIdle() }
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Primary Authentication Form (Mobile OTP + Google + Email fallback)
// ─────────────────────────────────────────────────────────────────────────────
@Composable
private fun MainAuthForm(
    uiState: AuthUiState,
    onRequestOtp: (String) -> Unit,
    onGoogleSignInStarted: () -> Unit,
    onGoogleTokenReceived: (String) -> Unit,
    onEmailLogin: (String, String) -> Unit,
    onNavigateToRegister: () -> Unit,
    onResetState: () -> Unit
) {
    var phoneNumber by remember { mutableStateOf("") }
    var showEmailFallback by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val isLoading = uiState is AuthUiState.SendingOtp || uiState is AuthUiState.AuthenticatingGoogle

    HudCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = CyanDim,
        fillColor = HudCardFill
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (!showEmailFallback) {
                // ── MOBILE NUMBER INPUT ──
                Text(
                    text = "MOBILE AUTHENTICATION",
                    style = MaterialTheme.typography.titleMedium,
                    color = CyanPrimary,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp
                )

                OutlinedTextField(
                    value = phoneNumber,
                    onValueChange = { phoneNumber = it },
                    label = { Text("Phone Number (+ Country Code)") },
                    placeholder = { Text("+1234567890", color = TextMuted) },
                    leadingIcon = {
                        Icon(Icons.Default.Phone, contentDescription = null, tint = CyanPrimary)
                    },
                    trailingIcon = {
                        if (phoneNumber.isNotEmpty()) {
                            IconButton(onClick = { phoneNumber = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear", tint = TextSecondary)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !isLoading,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Phone,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            focusManager.clearFocus()
                            if (phoneNumber.isNotBlank() && !isLoading) {
                                onRequestOtp(phoneNumber)
                            }
                        }
                    ),
                    colors = authTextFieldColors(),
                    shape = RoundedCornerShape(4.dp)
                )

                Button(
                    onClick = {
                        focusManager.clearFocus()
                        onRequestOtp(phoneNumber)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(4.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanPrimary,
                        contentColor = HudBackground
                    ),
                    enabled = !isLoading && phoneNumber.isNotBlank()
                ) {
                    if (uiState is AuthUiState.SendingOtp) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = HudBackground,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "SENDING OTP...",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Text(
                            text = "REQUEST OTP",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // ── OR DIVIDER ──
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HorizontalDivider(modifier = Modifier.weight(1f), color = CyanDim.copy(alpha = 0.3f))
                    Text(
                        text = "  OR  ",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        letterSpacing = 1.sp
                    )
                    HorizontalDivider(modifier = Modifier.weight(1f), color = CyanDim.copy(alpha = 0.3f))
                }

                // ── GOOGLE SIGN-IN BUTTON ──
                OutlinedButton(
                    onClick = {
                        coroutineScope.launch {
                            try {
                                onGoogleSignInStarted()
                                val webClientId = BuildConfig.GOOGLE_WEB_CLIENT_ID
                                if (webClientId.isBlank()) {
                                    onResetState()
                                    return@launch
                                }

                                val credentialManager = CredentialManager.create(context)
                                val googleIdOption = GetGoogleIdOption.Builder()
                                    .setFilterByAuthorizedAccounts(false)
                                    .setServerClientId(webClientId)
                                    .setAutoSelectEnabled(false)
                                    .build()

                                val request = GetCredentialRequest.Builder()
                                    .addCredentialOption(googleIdOption)
                                    .build()

                                val result = credentialManager.getCredential(
                                    request = request,
                                    context = context
                                )

                                val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(result.credential.data)
                                val idToken = googleIdTokenCredential.idToken
                                onGoogleTokenReceived(idToken)
                            } catch (e: GetCredentialCancellationException) {
                                onResetState()
                            } catch (e: GetCredentialException) {
                                onResetState()
                            } catch (e: Exception) {
                                onResetState()
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(4.dp),
                    border = ButtonDefaults.outlinedButtonBorder.copy(
                        brush = androidx.compose.ui.graphics.SolidColor(CyanDim)
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = HudCardFillLight,
                        contentColor = TextPrimary
                    ),
                    enabled = !isLoading
                ) {
                    if (uiState is AuthUiState.AuthenticatingGoogle) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = CyanPrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "AUTHORIZING...",
                            style = MaterialTheme.typography.labelLarge,
                            color = CyanPrimary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.AccountCircle,
                            contentDescription = null,
                            tint = CyanPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "CONTINUE WITH GOOGLE",
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary
                        )
                    }
                }

                // ── TOGGLE EMAIL FALLBACK ──
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showEmailFallback = true },
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "Use email & password instead",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }

            } else {
                // ── EMAIL / PASSWORD FALLBACK ──
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "EMAIL SIGN IN",
                        style = MaterialTheme.typography.titleMedium,
                        color = CyanPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    TextButton(onClick = { showEmailFallback = false }) {
                        Text("Use Mobile OTP", color = CyanPrimary, style = MaterialTheme.typography.labelMedium)
                    }
                }

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email") },
                    leadingIcon = { Icon(Icons.Default.Email, contentDescription = null, tint = CyanPrimary) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !isLoading,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                    colors = authTextFieldColors(),
                    shape = RoundedCornerShape(4.dp)
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = CyanPrimary) },
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = if (passwordVisible) "Hide password" else "Show password",
                                tint = TextSecondary
                            )
                        }
                    },
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !isLoading,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        focusManager.clearFocus()
                        if (email.isNotBlank() && password.isNotBlank() && !isLoading) {
                            onEmailLogin(email, password)
                        }
                    }),
                    colors = authTextFieldColors(),
                    shape = RoundedCornerShape(4.dp)
                )

                Button(
                    onClick = {
                        focusManager.clearFocus()
                        onEmailLogin(email, password)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(4.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = HudBackground),
                    enabled = !isLoading && email.isNotBlank() && password.isNotBlank()
                ) {
                    Text(
                        text = "SIGN IN",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Don't have an account? ", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Text(
                        text = "Register",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = CyanPrimary,
                        modifier = Modifier.clickable { onNavigateToRegister() }
                    )
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// OTP Verification Form (Shown when OTP is Sent)
// ─────────────────────────────────────────────────────────────────────────────
@Composable
private fun OtpVerificationForm(
    phoneNumber: String,
    resendAfterMs: Long,
    isLoading: Boolean,
    onVerify: (String) -> Unit,
    onResend: () -> Unit,
    onChangePhone: () -> Unit
) {
    var otpCode by remember { mutableStateOf("") }
    var secondsLeft by remember { mutableStateOf(0) }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(resendAfterMs) {
        while (true) {
            val remaining = ((resendAfterMs - System.currentTimeMillis()) / 1000).toInt()
            secondsLeft = if (remaining > 0) remaining else 0
            if (secondsLeft <= 0) break
            delay(1000L)
        }
    }

    HudCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = CyanPrimary,
        fillColor = HudCardFill
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Security,
                contentDescription = null,
                tint = CyanPrimary,
                modifier = Modifier.size(36.dp)
            )

            Text(
                text = "ENTER VERIFICATION CODE",
                style = MaterialTheme.typography.titleMedium,
                color = CyanPrimary,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )

            Text(
                text = "Enter the 6-digit code sent to\n$phoneNumber",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                textAlign = TextAlign.Center
            )

            // OTP Input Field
            OutlinedTextField(
                value = otpCode,
                onValueChange = { input ->
                    if (input.length <= 6 && input.all { it.isDigit() }) {
                        otpCode = input
                        if (input.length == 6 && !isLoading) {
                            focusManager.clearFocus()
                            onVerify(input)
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                textStyle = LocalTextStyle.current.copy(
                    textAlign = TextAlign.Center,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 8.sp,
                    color = CyanBright
                ),
                placeholder = {
                    Text(
                        text = "••••••",
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        fontSize = 26.sp,
                        letterSpacing = 8.sp,
                        color = TextMuted
                    )
                },
                singleLine = true,
                enabled = !isLoading,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.NumberPassword,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        focusManager.clearFocus()
                        if (otpCode.length == 6 && !isLoading) {
                            onVerify(otpCode)
                        }
                    }
                ),
                colors = authTextFieldColors(),
                shape = RoundedCornerShape(4.dp)
            )

            // Verify Button
            Button(
                onClick = {
                    focusManager.clearFocus()
                    onVerify(otpCode)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(4.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CyanPrimary,
                    contentColor = HudBackground
                ),
                enabled = !isLoading && otpCode.length == 6
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = HudBackground,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "VERIFYING...",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                } else {
                    Text(
                        text = "VERIFY & ENTER",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Resend & Change Phone Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onChangePhone) {
                    Text("Change Number", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                }

                if (secondsLeft > 0) {
                    Text(
                        text = "Resend in ${secondsLeft}s",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                } else {
                    TextButton(onClick = onResend, enabled = !isLoading) {
                        Text("Resend Code", color = CyanPrimary, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Register Screen (Kept for fallback email account creation)
// ─────────────────────────────────────────────────────────────────────────────
@Composable
fun RegisterScreen(
    onRegisterSuccess: () -> Unit,
    onNavigateToLogin: () -> Unit,
    viewModel: AuthViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var confirmPasswordVisible by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val scrollState = rememberScrollState()

    LaunchedEffect(uiState) {
        if (uiState is AuthUiState.Success) {
            onRegisterSuccess()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(HudBackground)
            .scanLineOverlay()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "F.R.I.D.A.Y.",
                style = MaterialTheme.typography.displayLarge,
                color = CyanPrimary,
                fontWeight = FontWeight.Bold,
                letterSpacing = 4.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "CREATE ACCOUNT",
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
                letterSpacing = 2.sp
            )

            Spacer(modifier = Modifier.height(28.dp))

            HudCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = CyanDim,
                fillColor = HudCardFill
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Email") },
                        leadingIcon = { Icon(Icons.Default.Email, contentDescription = null, tint = CyanPrimary) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        colors = authTextFieldColors(),
                        shape = RoundedCornerShape(4.dp)
                    )

                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password (min 8 chars)") },
                        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = CyanPrimary) },
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        colors = authTextFieldColors(),
                        shape = RoundedCornerShape(4.dp)
                    )

                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it },
                        label = { Text("Confirm Password") },
                        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = CyanPrimary) },
                        visualTransformation = if (confirmPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        colors = authTextFieldColors(),
                        shape = RoundedCornerShape(4.dp)
                    )

                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            viewModel.register(email, password, confirmPassword)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(4.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = HudBackground)
                    ) {
                        Text("CREATE ACCOUNT", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text("Already registered? ", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        Text(
                            text = "Sign in",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = CyanPrimary,
                            modifier = Modifier.clickable { onNavigateToLogin() }
                        )
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Reusable Auth TextField Palette
// ─────────────────────────────────────────────────────────────────────────────
@Composable
fun authTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = CyanPrimary,
    unfocusedBorderColor = CyanDim,
    focusedLabelColor = CyanPrimary,
    unfocusedLabelColor = TextSecondary,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedContainerColor = HudCardFillLight,
    unfocusedContainerColor = HudCardFill,
    cursorColor = CyanPrimary
)
