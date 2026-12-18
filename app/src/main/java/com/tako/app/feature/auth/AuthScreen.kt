package com.tako.app.feature.auth

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tako.app.R
import com.tako.app.ui.theme.TakoColors

@Composable
fun AuthScreen(
    state: AuthUiState,
    onSignIn: (String, String) -> Unit,
    onRegister: (String, String, String, String) -> Unit,
    onVerify: (String, String) -> Unit,
    onResendCode: (String) -> Unit
) {
    var registering by rememberSaveable { mutableStateOf(false) }
    var identifier by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var verificationCode by rememberSaveable { mutableStateOf("") }
    var verificationAddress by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(state.verificationEmail) {
        state.verificationEmail?.let {
            verificationAddress = it
            verificationCode = ""
        }
    }
    LaunchedEffect(state.loginIdentifier) {
        state.loginIdentifier?.let {
            identifier = it
            registering = false
            verificationCode = ""
        }
    }

    Box(
        modifier = Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(TakoColors.BackgroundDeep, TakoColors.Background, TakoColors.LavenderContainer.copy(alpha = 0.28f)))
        ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                Modifier.size(112.dp).border(1.dp, TakoColors.Lavender.copy(alpha = 0.35f), RoundedCornerShape(34.dp)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.tako_mascot),
                    contentDescription = "Mascote TAKO",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(96.dp)
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "TAKO",
                color = TakoColors.TextPrimary,
                fontSize = 30.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 4.sp
            )
            Spacer(Modifier.height(5.dp))
            Text(
                "Suas pessoas, do seu jeito",
                color = TakoColors.TextSecondary,
                style = MaterialTheme.typography.labelSmall,
                letterSpacing = 0.8.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(25.dp))

            Card(
                modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth()
                    .border(1.dp, TakoColors.Outline, RoundedCornerShape(28.dp)),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = TakoColors.Surface.copy(alpha = 0.96f))
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        when {
                            state.verificationEmail != null -> "Confirme seu e-mail"
                            registering -> "Crie seu espaço"
                            else -> "Que bom ter você aqui"
                        },
                        color = TakoColors.TextPrimary,
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        state.notice ?: if (registering) "Preencha seus dados para começar no TAKO." else "Entre para continuar suas conversas.",
                        color = TakoColors.TextSecondary,
                        style = MaterialTheme.typography.bodyMedium
                    )

                    if (state.verificationEmail != null) {
                        if (verificationAddress.isBlank()) {
                            AuthField(
                                verificationAddress,
                                { verificationAddress = it.take(254) },
                                "E-mail usado no cadastro",
                                keyboardType = KeyboardType.Email,
                                imeAction = ImeAction.Next
                            )
                        } else {
                            Text(
                                verificationAddress,
                                color = TakoColors.TextPrimary,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        AuthField(
                            verificationCode,
                            { verificationCode = it.filter(Char::isLetterOrDigit).take(64) },
                            "Código recebido por e-mail",
                            supporting = "O código expira após 20 minutos.",
                            imeAction = ImeAction.Done
                        )
                    } else {
                        if (registering) {
                            AuthField(name, { name = it.take(32) }, "Nome de exibição", imeAction = ImeAction.Next)
                            AuthField(email, { email = it.take(254) }, "E-mail", keyboardType = KeyboardType.Email, imeAction = ImeAction.Next)
                            AuthField(
                                username,
                                { username = it.take(24) },
                                "Nome de usuário",
                                supporting = "3–24 caracteres: letras, números e _",
                                imeAction = ImeAction.Next
                            )
                        } else {
                            AuthField(identifier, { identifier = it.take(254) }, "E-mail ou nome de usuário", imeAction = ImeAction.Next)
                        }
                        AuthField(
                            password,
                            { password = it.take(256) },
                            "Senha",
                            supporting = if (registering) "Mínimo de 10 caracteres" else null,
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                            password = true
                        )
                    }

                    state.error?.let { message ->
                        Text(
                            message,
                            Modifier.fillMaxWidth().background(TakoColors.ErrorContainer, RoundedCornerShape(14.dp)).padding(13.dp),
                            color = TakoColors.Error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    Button(
                        onClick = {
                            when {
                                state.verificationEmail != null -> onVerify(verificationAddress, verificationCode)
                                registering -> onRegister(name, username, email, password)
                                else -> onSignIn(identifier, password)
                            }
                        },
                        enabled = !state.isSubmitting && !state.isLoading && if (state.verificationEmail != null) verificationCode.isNotBlank() else formReady(registering, name, username, email, identifier, password),
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                        shape = RoundedCornerShape(17.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TakoColors.Lavender,
                            contentColor = TakoColors.OnLavender,
                            disabledContainerColor = TakoColors.LavenderContainer,
                            disabledContentColor = TakoColors.TextMuted
                        )
                    ) {
                        if (state.isSubmitting) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = TakoColors.OnLavender)
                        else Text(
                            if (state.verificationEmail != null) "Confirmar e-mail" else if (registering) "Criar minha conta" else "Entrar",
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (state.verificationEmail != null) {
                        TextButton(onClick = { onResendCode(verificationAddress) }, modifier = Modifier.fillMaxWidth(), enabled = !state.isSubmitting && verificationAddress.isNotBlank()) {
                            Text("Reenviar código", color = TakoColors.Lavender, fontWeight = FontWeight.SemiBold)
                        }
                        TextButton(onClick = { registering = false; verificationCode = "" }, modifier = Modifier.fillMaxWidth()) {
                            Text("Voltar para entrar", color = TakoColors.TextSecondary)
                        }
                    } else {
                        TextButton(onClick = { registering = !registering }, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                if (registering) "Já tem conta?  Entrar" else "Ainda não tem conta?  Cadastre-se",
                                color = TakoColors.Lavender,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(
                "Conexão protegida  ·  seus dados ficam seguros",
                color = TakoColors.TextMuted,
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun AuthField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    supporting: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    password: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        supportingText = supporting?.let { hint -> ({ Text(hint) }) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedTextColor = TakoColors.TextPrimary,
            unfocusedTextColor = TakoColors.TextPrimary,
            focusedContainerColor = TakoColors.BackgroundDeep,
            unfocusedContainerColor = TakoColors.BackgroundDeep,
            focusedBorderColor = TakoColors.Lavender,
            unfocusedBorderColor = TakoColors.Outline,
            focusedLabelColor = TakoColors.Lavender,
            unfocusedLabelColor = TakoColors.TextMuted,
            cursorColor = TakoColors.Lavender
        )
    )
}

private fun formReady(
    registering: Boolean,
    name: String,
    username: String,
    email: String,
    identifier: String,
    password: String
): Boolean = if (registering) {
    name.isNotBlank() && username.length in 3..24 && email.isNotBlank() && password.length >= 10
} else {
    identifier.isNotBlank() && password.isNotBlank()
}
