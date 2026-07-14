package com.aurora.irc.ui.connect

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aurora.irc.ui.theme.AuroraPinkLight
import com.aurora.irc.ui.theme.AuroraTealLight
import com.aurora.irc.ui.theme.AuroraVioletLight
import com.aurora.irc.ui.theme.PastelLilac
import com.aurora.irc.ui.theme.PastelMint
import com.aurora.irc.ui.theme.PastelRose

/** First-run screen: pick a nick, pick a channel, dive into Libera.Chat. */
@Composable
fun ConnectScreen(
    isConnecting: Boolean,
    initialNick: String,
    initialChannel: String,
    initialSaslAccount: String,
    initialSaslPassword: String,
    onConnect: (nick: String, channel: String, saslAccount: String, saslPassword: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Re-seed the fields when stored preferences arrive asynchronously.
    var nick by rememberSaveable(initialNick) { mutableStateOf(initialNick) }
    var channel by rememberSaveable(initialChannel) { mutableStateOf(initialChannel) }
    var saslAccount by rememberSaveable(initialSaslAccount) { mutableStateOf(initialSaslAccount) }
    var saslPassword by rememberSaveable(initialSaslPassword) { mutableStateOf(initialSaslPassword) }
    var showSasl by rememberSaveable { mutableStateOf(initialSaslAccount.isNotEmpty()) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(PastelMint, PastelLilac, PastelRose)))
            .imePadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "Aurora",
            fontSize = 44.sp,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleLarge.copy(
                brush = Brush.linearGradient(
                    listOf(AuroraTealLight, AuroraVioletLight, AuroraPinkLight),
                ),
            ),
        )
        Text(
            "IRC, mais joli.",
            style = MaterialTheme.typography.bodyLarge,
            color = Color(0xFF5A5470),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(32.dp))

        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.85f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = nick,
                    onValueChange = { nick = it.filter { c -> !c.isWhitespace() } },
                    label = { Text("Pseudo") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = channel,
                    onValueChange = { channel = it.filter { c -> !c.isWhitespace() } },
                    label = { Text("Canal") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                androidx.compose.material3.TextButton(
                    onClick = { showSasl = !showSasl },
                    modifier = Modifier.align(androidx.compose.ui.Alignment.Start),
                ) {
                    Text(if (showSasl) "Masquer le compte (SASL)" else "Compte (SASL) — optionnel")
                }
                if (showSasl) {
                    OutlinedTextField(
                        value = saslAccount,
                        onValueChange = { saslAccount = it.filter { c -> !c.isWhitespace() } },
                        label = { Text("Compte NickServ") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = saslPassword,
                        onValueChange = { saslPassword = it },
                        label = { Text("Mot de passe") },
                        singleLine = true,
                        visualTransformation =
                            androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Button(
                    onClick = { onConnect(nick, channel, saslAccount, saslPassword) },
                    enabled = nick.isNotBlank() && channel.isNotBlank() && !isConnecting,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AuroraVioletLight),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Text(
                        if (isConnecting) "Connexion…" else "Rejoindre Libera.Chat",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Text(
            "irc.libera.chat · TLS 6697",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF8A84A0),
        )
    }
}
