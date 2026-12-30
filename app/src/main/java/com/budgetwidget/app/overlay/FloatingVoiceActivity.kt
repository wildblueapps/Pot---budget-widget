package com.budgetwidget.app.overlay

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.budgetwidget.app.BudgetApplication
import com.budgetwidget.app.data.AppSettings
import com.budgetwidget.app.data.PacingCalculator
import com.budgetwidget.app.data.TransactionSource
import com.budgetwidget.app.logging.ErrorLogger
import com.budgetwidget.app.ui.theme.BudgetWidgetTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private sealed interface VoiceUiState {
    data object RequestingPermission : VoiceUiState
    data object Listening : VoiceUiState
    data class Partial(val text: String) : VoiceUiState
    data class ConfirmPending(val spoken: String, val parsed: ParsedVoiceSpend) : VoiceUiState
    data class Saved(val message: String) : VoiceUiState
    data class Error(val message: String) : VoiceUiState
}

class FloatingVoiceActivity : ComponentActivity() {

    private var speechRecognizer: SpeechRecognizer? = null
    private var uiState by mutableStateOf<VoiceUiState>(VoiceUiState.RequestingPermission)

    private val audioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startListening()
        } else {
            uiState = VoiceUiState.Error("Microphone permission is required to dictate expenses.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as BudgetApplication

        setContent {
            val settings by app.settingsDataStore.settingsFlow.collectAsStateWithLifecycle(initialValue = AppSettings())
            BudgetWidgetTheme(
                themeMode = settings.themeMode,
                accentPreset = settings.accentPreset
            ) {
                VoiceOverlayContent(
                    state = uiState,
                    currencySymbol = settings.currencySymbol,
                    onCancel = { finish() },
                    onRetry = { checkPermissionAndListen() },
                    onConfirmSave = { parsed -> commitParsed(parsed) }
                )
            }
        }

        checkPermissionAndListen()
    }

    private fun checkPermissionAndListen() {
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (granted) {
            startListening()
        } else {
            uiState = VoiceUiState.RequestingPermission
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            val msg = "Speech recognition service is not available on this device."
            ErrorLogger.log("VoiceSTT", msg)
            uiState = VoiceUiState.Error(msg)
            return
        }

        speechRecognizer?.destroy()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    uiState = VoiceUiState.Listening
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    val reason = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch an amount. Try saying 'Lunch 6.50' or 'Coffee three twenty'."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech heard."
                        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech engine network error."
                        else -> "Speech recognition error ($error)."
                    }
                    ErrorLogger.log("VoiceSTT", "SpeechRecognizer error code=$error: $reason")
                    uiState = VoiceUiState.Error(reason)
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!text.isNullOrBlank()) {
                        uiState = VoiceUiState.Partial(text)
                    }
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                    val bestMatch = matches.firstOrNull().orEmpty()
                    val parsed = matches.firstNotNullOfOrNull { VoiceSpendParser.parse(it) }
                    if (parsed == null) {
                        ErrorLogger.log("VoiceSTT", "Could not parse spend from: '$bestMatch'")
                        uiState = VoiceUiState.Error("Couldn't find an amount in \"$bestMatch\".")
                        return
                    }

                    lifecycleScope.launch {
                        val app = application as BudgetApplication
                        val settings = app.settingsDataStore.getSettings()
                        if (settings.voiceAutoSave) {
                            commitParsed(parsed)
                        } else {
                            uiState = VoiceUiState.ConfirmPending(bestMatch, parsed)
                        }
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.UK.toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        uiState = VoiceUiState.Listening
        speechRecognizer?.startListening(intent)
    }

    private fun commitParsed(parsed: ParsedVoiceSpend) {
        lifecycleScope.launch {
            val app = application as BudgetApplication
            val settings = app.settingsDataStore.getSettings()
            val signed = if (parsed.isRefund) parsed.amountCents else -parsed.amountCents
            val source = if (parsed.isRefund) TransactionSource.REFUND else TransactionSource.VOICE
            app.repository.addTransaction(
                amountCents = signed,
                note = parsed.note,
                source = source
            )
            val amt = PacingCalculator.formatMoney(signed, settings.currencySymbol, showPlus = true)
            uiState = VoiceUiState.Saved("Saved $amt • ${parsed.note}")
            delay(650)
            finish()
        }
    }

    override fun onDestroy() {
        speechRecognizer?.destroy()
        speechRecognizer = null
        super.onDestroy()
    }
}

@Composable
private fun VoiceOverlayContent(
    state: VoiceUiState,
    currencySymbol: String,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onConfirmSave: (ParsedVoiceSpend) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onCancel
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = {}
                ),
            shape = RoundedCornerShape(26.dp),
            color = Color(0xF214141A)
        ) {
            Column(
                modifier = Modifier
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(26.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(0x2922C55E)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = "Microphone",
                                tint = Color(0xFF4ADE80)
                            )
                        }
                        Text(
                            text = "Dictate Spend",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onCancel) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color(0xB3FFFFFF))
                    }
                }

                when (state) {
                    VoiceUiState.RequestingPermission -> {
                        Text("Requesting microphone permission…", color = Color(0xCCFFFFFF), fontSize = 14.sp)
                    }

                    VoiceUiState.Listening -> {
                        Text("Listening…", color = Color(0xFF86EFAC), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Try \"Lunch £6.50\", \"Coffee three twenty\", or \"5 quid petrol\"",
                            color = Color(0x99FFFFFF),
                            fontSize = 13.sp
                        )
                    }

                    is VoiceUiState.Partial -> {
                        Text("\"${state.text}\"", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    }

                    is VoiceUiState.ConfirmPending -> {
                        var secondsLeft by remember(state) { mutableIntStateOf(2) }
                        var cancelled by remember(state) { mutableStateOf(false) }

                        LaunchedEffect(state) {
                            delay(1000)
                            if (!cancelled) secondsLeft = 1
                            delay(1000)
                            if (!cancelled) onConfirmSave(state.parsed)
                        }

                        val signed = if (state.parsed.isRefund) state.parsed.amountCents else -state.parsed.amountCents
                        val formatted = PacingCalculator.formatMoney(signed, currencySymbol, showPlus = true)

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "$formatted • ${state.parsed.note}",
                                color = if (state.parsed.isRefund) Color(0xFF86EFAC) else Color.White,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Heard \"${state.spoken}\" — saving in ${secondsLeft}s",
                                color = Color(0x99FFFFFF),
                                fontSize = 12.sp
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        cancelled = true
                                        onCancel()
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text("Undo", color = Color.White)
                                }
                                Button(
                                    onClick = {
                                        cancelled = true
                                        onConfirmSave(state.parsed)
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22C55E))
                                ) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
                                    Text(" Save Now", color = Color.Black, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    is VoiceUiState.Saved -> {
                        Text(state.message, color = Color(0xFF86EFAC), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }

                    is VoiceUiState.Error -> {
                        Text(state.message, color = Color(0xFFFCA5A5), fontSize = 14.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                                Text("Close", color = Color.White)
                            }
                            Button(
                                onClick = onRetry,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22C55E))
                            ) {
                                Text("Try Again", color = Color.Black, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
