package com.cista.app.ui.onboarding

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cista.app.core.HumanError
import com.cista.app.data.telegram.ConnectionCheckResult
import com.cista.app.data.telegram.DetectedChat
import com.cista.app.ui.CistaViewModel
import com.cista.app.ui.components.CistaDragonflyMark
import com.cista.app.ui.theme.CistaThemeDefaults

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(
    viewModel: CistaViewModel,
    allowSkip: Boolean,
    onFinished: () -> Unit
) {
    val state by viewModel.onboarding.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Configurar Cista.", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    if (state.step > 1) {
                        IconButton(onClick = { viewModel.goToOnboardingStep(state.step - 1) }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Anterior")
                        }
                    }
                },
                actions = {
                    if (allowSkip) {
                        TextButton(onClick = onFinished) {
                            Text("Más tarde")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            LinearProgressIndicator(
                progress = { state.step / 3f },
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "Paso ${state.step} de 3",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )

            when (state.step) {
                1 -> Step1BotToken(
                    token = state.tokenInput,
                    isValidating = state.isValidatingToken,
                    onTokenChange = viewModel::updateOnboardingToken,
                    onOpenBotFather = {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/BotFather"))
                        runCatching { context.startActivity(intent) }
                    },
                    onValidate = viewModel::validateBotToken
                )

                2 -> Step2LinkChannel(
                    botUsername = state.validatedBotUsername ?: "tu_bot",
                    isDetecting = state.isDetectingChats,
                    detectedChats = state.detectedChats,
                    manualChatId = state.selectedChatId,
                    onDetect = viewModel::detectChatsAutomatically,
                    onSelectChat = { chat, topicId, topicName ->
                        viewModel.selectDetectedChat(chat, topicId, topicName)
                    },
                    onManualProceed = { chatId, topicId ->
                        viewModel.setManualChatId(chatId, topicId)
                        viewModel.goToOnboardingStep(3)
                    }
                )

                3 -> Step3VerifyAndRestore(
                    botUsername = state.validatedBotUsername.orEmpty(),
                    chatTitle = state.selectedChatTitle.ifBlank { state.selectedChatId },
                    topicName = state.selectedTopicName,
                    isTesting = state.isTestingConnection,
                    isRestoring = state.isRestoringIndex,
                    connectionResult = state.connectionResult,
                    onTestConnection = { viewModel.testAndSaveConnection(onFinished) },
                    onRestoreBackup = { viewModel.restoreDetectedBackupInOnboarding(onFinished) },
                    onSkipRestore = onFinished
                )
            }

            state.error?.let { err ->
                HumanErrorCard(err)
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Step1BotToken(
    token: String,
    isValidating: Boolean,
    onTokenChange: (String) -> Unit,
    onOpenBotFather: () -> Unit,
    onValidate: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CistaDragonflyMark(
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(48.dp)
        )
        Text(
            text = "1. Crea tu bot personal en Telegram",
            style = MaterialTheme.typography.headlineSmall
        )
    }
    Text(
        text = "Tus fotos y videos viajarán directo desde tu teléfono a tu propio canal o grupo privado, sin servidores intermedios ni suscripciones.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Cómo obtener el token en 30 segundos:", fontWeight = FontWeight.SemiBold)
            Text("1. Abre @BotFather en Telegram y envía /newbot.", style = MaterialTheme.typography.bodyMedium)
            Text("2. Ponle un nombre (por ejemplo: Mi Galería Cista).", style = MaterialTheme.typography.bodyMedium)
            Text("3. Copia el código largo (token) que te entrega y pégalo abajo.", style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.height(4.dp))
            OutlinedButton(onClick = onOpenBotFather) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Abrir @BotFather en Telegram")
            }
        }
    }

    OutlinedTextField(
        value = token,
        onValueChange = onTokenChange,
        label = { Text("Token del bot") },
        placeholder = { Text("123456789:AAH...") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )

    Button(
        onClick = onValidate,
        enabled = !isValidating && token.isNotBlank(),
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
    ) {
        if (isValidating) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text("Validando bot…")
        } else {
            Text("Validar bot y continuar")
        }
    }
}

@Composable
private fun Step2LinkChannel(
    botUsername: String,
    isDetecting: Boolean,
    detectedChats: List<DetectedChat>,
    manualChatId: String,
    onDetect: () -> Unit,
    onSelectChat: (DetectedChat, Int?, String?) -> Unit,
    onManualProceed: (String, Int?) -> Unit
) {
    var showManual by remember { mutableStateOf(false) }
    var manualIdText by remember { mutableStateOf(manualChatId) }
    var manualTopicText by remember { mutableStateOf("") }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = CistaThemeDefaults.colors.statusBackedUpFg)
        Text("Bot conectado: @$botUsername", fontWeight = FontWeight.SemiBold)
    }

    Text(
        text = "2. Vincula tu canal o grupo privado",
        style = MaterialTheme.typography.headlineSmall
    )

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Pasos sencillos:", fontWeight = FontWeight.SemiBold)
            Text("1. Crea un canal privado o grupo privado en Telegram (puede tener Temas/Topics si quieres).", style = MaterialTheme.typography.bodyMedium)
            Text("2. Añade a @$botUsername como administrador (con permiso para publicar, fijar y eliminar mensajes).", style = MaterialTheme.typography.bodyMedium)
            Text("3. Escribe cualquier palabra (ej. \"hola\") en ese canal/grupo y pulsa el botón de abajo.", style = MaterialTheme.typography.bodyMedium)
        }
    }

    Button(
        onClick = onDetect,
        enabled = !isDetecting,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
    ) {
        if (isDetecting) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text("Buscando tu canal o grupo…")
        } else {
            Icon(Icons.Rounded.Radar, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Detectar automáticamente")
        }
    }

    if (detectedChats.isNotEmpty()) {
        Text("Destinos encontrados:", fontWeight = FontWeight.SemiBold)
        detectedChats.forEach { chat ->
            DetectedChatCard(chat = chat, onSelect = onSelectChat)
        }
    }

    TextButton(onClick = { showManual = !showManual }) {
        Text(if (showManual) "Ocultar opción manual" else "¿Prefieres escribir el ID manualmente?")
    }

    AnimatedVisibility(visible = showManual) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = manualIdText,
                onValueChange = { manualIdText = it },
                label = { Text("ID del canal o grupo (ej. -1001234567890)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = manualTopicText,
                onValueChange = { manualTopicText = it.filter(Char::isDigit) },
                label = { Text("ID de Tema / Topic (opcional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(
                onClick = { onManualProceed(manualIdText, manualTopicText.toIntOrNull()) },
                enabled = manualIdText.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Continuar con este ID")
            }
        }
    }
}

@Composable
private fun DetectedChatCard(
    chat: DetectedChat,
    onSelect: (DetectedChat, Int?, String?) -> Unit
) {
    var chosenTopicId by remember { mutableStateOf<Int?>(null) }
    var chosenTopicName by remember { mutableStateOf<String?>(null) }

    Card(
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Forum, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column(modifier = Modifier.weight(1f)) {
                    Text(chat.title, fontWeight = FontWeight.SemiBold)
                    val typeLabel = when {
                        chat.type == "channel" -> "Canal privado"
                        chat.isForum -> "Grupo con Temas (Foro)"
                        else -> "Grupo privado"
                    }
                    Text(typeLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            if (chat.pinnedIndexDocument != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Rounded.Restore,
                        contentDescription = null,
                        tint = CistaThemeDefaults.colors.statusBackedUpFg,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        "Encontramos un respaldo previo de Cista. aquí (se podrá restaurar en el paso siguiente).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CistaThemeDefaults.colors.statusBackedUpFg
                    )
                }
            }

            if (chat.isForum && chat.detectedTopics.isNotEmpty()) {
                Text("Tema de destino (opcional):", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = chosenTopicId == null,
                        onClick = {
                            chosenTopicId = null
                            chosenTopicName = null
                        },
                        label = { Text("# General") }
                    )
                    chat.detectedTopics.take(4).forEach { topic ->
                        FilterChip(
                            selected = chosenTopicId == topic.threadId,
                            onClick = {
                                chosenTopicId = topic.threadId
                                chosenTopicName = topic.name
                            },
                            label = { Text(topic.name) }
                        )
                    }
                }
            }

            Button(
                onClick = { onSelect(chat, chosenTopicId, chosenTopicName) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Usar este destino")
            }
        }
    }
}

@Composable
private fun Step3VerifyAndRestore(
    botUsername: String,
    chatTitle: String,
    topicName: String?,
    isTesting: Boolean,
    isRestoring: Boolean,
    connectionResult: ConnectionCheckResult?,
    onTestConnection: () -> Unit,
    onRestoreBackup: () -> Unit,
    onSkipRestore: () -> Unit
) {
    Text(
        text = "3. Probar conexión",
        style = MaterialTheme.typography.headlineSmall
    )
    Text(
        text = "Verificaremos que @$botUsername puede enviar archivos, fijar el índice de respaldo y gestionar la papelera en \"$chatTitle\"${if (topicName != null) " (Tema: $topicName)" else ""}.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    if (connectionResult == null) {
        Button(
            onClick = onTestConnection,
            enabled = !isTesting,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            if (isTesting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text("Probando conexión…")
            } else {
                Icon(Icons.Rounded.CloudDone, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Probar conexión y finalizar")
            }
        }
    } else {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = CistaThemeDefaults.colors.statusBackedUpFg)
                    Text("Conexión verificada", fontWeight = FontWeight.Bold)
                }
                Text("• Publicar fotos y videos: ${if (connectionResult.canPost) "Listo" else "Revisar permisos"}")
                Text("• Fijar índice automático: ${if (connectionResult.canPin) "Listo" else "Recomendado activar"}")
                Text("• Eliminar mensajes (Papelera): ${if (connectionResult.canDelete) "Listo" else "Opcional"}")
            }
        }

        if (connectionResult.existingPinnedIndexFileId != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Encontramos un respaldo anterior", fontWeight = FontWeight.Bold)
                    Text(
                        "Este canal ya contiene un índice de Cista. Puedes recuperar todo tu catálogo de fotos y álbumes ahora mismo.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(
                        onClick = onRestoreBackup,
                        enabled = !isRestoring,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isRestoring) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Restaurando catálogo…")
                        } else {
                            Icon(Icons.Rounded.Restore, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Restaurar respaldo existente")
                        }
                    }
                    TextButton(onClick = onSkipRestore, modifier = Modifier.align(Alignment.End)) {
                        Text("Ir a la galería sin restaurar")
                    }
                }
            }
        }
    }
}

@Composable
fun HumanErrorCard(error: HumanError) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(error.title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onErrorContainer)
                Text(error.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
                Text(
                    "Sugerencia: ${error.suggestion}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                )
            }
        }
    }
}
