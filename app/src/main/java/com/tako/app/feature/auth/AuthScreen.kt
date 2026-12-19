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
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tako.app.R

private val TakoViolet = Color(0xFFBDA2FF)
private val CardBlack = Color(0xFF0D0D10)
private val FieldBlack = Color(0xFF151519)
private val Hairline = Color(0xFF29292F)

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
        state.verificationEmail?.let { verificationAddress = it; verificationCode = "" }
    }
    LaunchedEffect(state.loginIdentifier) {
        state.loginIdentifier?.let {
            identifier = it
            registering = false
            verificationCode = ""
        }
    }

    Box(
        modifier = Modifier.fillMaxSize().background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Image(
                painter = painterResource(R.drawable.tako_mascot),
                contentDescription = "Mascote TAKO",
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(112.dp)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "TAKO",
                color = Color.White,
                fontSize = 29.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 5.sp
            )
            Spacer(Modifier.height(5.dp))
            Text(
                "SUA COMUNIDADE. SUA CONVERSA.",
                color = Color(0xFF85858F),
                style = MaterialTheme.typography.labelSmall,
                letterSpacing = 1.4.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(26.dp))

            Card(
                modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth()
                    .border(1.dp, Hairline, RoundedCornerShape(30.dp)),
                shape = RoundedCornerShape(30.dp),
                colors = CardDefaults.cardColors(containerColor = CardBlack)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        when {
                            state.verificationEmail != null -> "Confirme seu e-mail"
                            registering -> "Criar conta"
                            else -> "Boas-vindas de volta"
                        },
                        color = Color.White,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        state.notice ?: if (registering) "Preencha seus dados para entrar no TAKO." else "Entre para continuar suas conversas.",
                        color = Color(0xFF9B9BA5),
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
                                color = Color.White,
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
                                username, { username = it.take(24) }, "Nome de usuário",
                                supporting = "3–24 caracteres: letras, números e _", imeAction = ImeAction.Next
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
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF321A20))
                        ) {
                            Text(message, Modifier.fillMaxWidth().padding(14.dp), color = Color(0xFFFFC7CE), style = MaterialTheme.typography.bodySmall)
                        }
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
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TakoViolet,
                            contentColor = Color(0xFF160D28),
                            disabledContainerColor = Color(0xFF4D465A),
                            disabledContentColor = Color(0xFFC8C1D3)
                        )
                    ) {
                        if (state.isSubmitting) CircularProgressIndicator(Modifier.size(21.dp), strokeWidth = 2.dp)
                        else Text(if (state.verificationEmail != null) "Confirmar e-mail" else if (registering) "Criar minha conta" else "Entrar", fontWeight = FontWeight.Bold)
                    }

                    if (state.verificationEmail != null) {
                        TextButton(onClick = { onResendCode(verificationAddress) }, modifier = Modifier.fillMaxWidth(), enabled = !state.isSubmitting && verificationAddress.isNotBlank()) {
                            Text("Reenviar código", color = TakoViolet, fontWeight = FontWeight.SemiBold)
                        }
                        TextButton(onClick = { registering = false; verificationCode = "" }, modifier = Modifier.fillMaxWidth()) {
                            Text("Voltar para entrar", color = Color(0xFF9B9BA5))
                        }
                    } else {
                        TextButton(onClick = { registering = !registering }, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                if (registering) "Já tem conta?  Entrar" else "Ainda não tem conta?  Cadastre-se",
                                color = TakoViolet,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(
                "Conexão protegida · Seus dados ficam seguros",
                color = Color(0xFF666670),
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
        shape = RoundedCornerShape(17.dp),
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.White,
            unfocusedTextColor = Color(0xFFE4E4E9),
            focusedContainerColor = FieldBlack,
            unfocusedContainerColor = FieldBlack,
            focusedBorderColor = TakoViolet,
            unfocusedBorderColor = Hairline,
            focusedLabelColor = TakoViolet,
            unfocusedLabelColor = Color(0xFF8E8E98),
            cursorColor = TakoViolet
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
