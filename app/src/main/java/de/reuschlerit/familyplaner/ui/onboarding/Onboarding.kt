package de.reuschlerit.familyplaner.ui.onboarding

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import dagger.hilt.android.lifecycle.HiltViewModel
import de.reuschlerit.familyplaner.data.AccountRepository
import de.reuschlerit.familyplaner.data.ApiError
import de.reuschlerit.familyplaner.shared.InviteCodes
import de.reuschlerit.familyplaner.shared.JoinStatus
import de.reuschlerit.familyplaner.ui.components.ColorPicker
import de.reuschlerit.familyplaner.ui.components.ErrorText
import de.reuschlerit.familyplaner.ui.theme.FpColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Inhalt eines Einladungs-QR-Codes / Links: familyplaner://join?server=...&code=... */
data class JoinLink(val server: String, val code: String) {
    companion object {
        fun parse(text: String): JoinLink? = runCatching {
            val uri = Uri.parse(text.trim())
            if (uri.scheme != "familyplaner" || uri.host != "join") return null
            JoinLink(uri.getQueryParameter("server") ?: return null, uri.getQueryParameter("code") ?: return null)
        }.getOrNull()
    }
}

@HiltViewModel
class OnboardingViewModel @Inject constructor(private val account: AccountRepository) : ViewModel() {
    var busy by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set

    private fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        viewModelScope.launch {
            try {
                block()
            } catch (e: ApiError) {
                error = e.message
            } catch (e: Exception) {
                error = e.message ?: "Unbekannter Fehler"
            } finally {
                busy = false
            }
        }
    }

    fun clearError() { error = null }

    fun setup(server: String, code: String, family: String, name: String, email: String, pw: String, pw2: String, color: String) {
        if (pw != pw2) { error = "Die Passwörter stimmen nicht überein."; return }
        run { account.setupFamily(server, code, family, name, email, pw, color) }
    }

    fun login(server: String, email: String, pw: String) = run { account.login(server, email, pw) }

    fun join(server: String, code: String, name: String, color: String) {
        if (!InviteCodes.isWellFormed(code)) { error = "Die Einladungs-ID hat 8 Zeichen, z. B. K7QX-M4PR."; return }
        run { account.join(server, code, name, color) }
    }

    private var host: de.reuschlerit.familyplaner.pairing.PairingHost? = null

    /** 0.20.0: Als Infoscreen auf die Einladung eines Elternhandys warten; liefert den Inhalt des QR-Codes. */
    fun startPairing(ips: List<String>): String {
        val h = host ?: de.reuschlerit.familyplaner.pairing.PairingHost(viewModelScope) { text ->
            val l = JoinLink.parse(text)
            if (l == null) "Ungültige Einladung."
            else try { busy = true; error = null; account.join(l.server, l.code, "", FpColors.Member[2]); null }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { ("Der Infoscreen erreicht den Server nicht: " + (e.message ?: "unbekannter Fehler")).also { error = it } }
            finally { busy = false }
        }.also { host = it; it.start() }
        return h.link(ips).toUri()
    }
    fun stopPairing() { host?.stop(); host = null }

    fun cancelPending() = account.cancelPending()

    /** Wartet auf die Bestätigung durch ein Elternteil. */
    fun pollLoop(onRejected: () -> Unit) {
        viewModelScope.launch {
            while (true) {
                val status = runCatching { account.pollPending() }.getOrNull()
                if (status == JoinStatus.APPROVED) break
                if (status == JoinStatus.REJECTED) { onRejected(); break }
                delay(5_000)
            }
        }
    }
}

private enum class Step { WELCOME, JOIN, INFOSCREEN, SETUP, LOGIN }

@Composable
fun OnboardingScreen(initialLink: JoinLink?, vm: OnboardingViewModel = hiltViewModel()) {
    var step by rememberSaveable { mutableStateOf(if (initialLink != null) Step.JOIN else Step.WELCOME) }
    var link by remember { mutableStateOf(initialLink) }
    LaunchedEffect(initialLink) { if (initialLink != null) { link = initialLink; step = Step.JOIN } }

    val back = { vm.clearError(); step = Step.WELCOME }
    when (step) {
        Step.WELCOME -> Welcome(onJoin = { step = Step.JOIN }, onInfoscreen = { step = Step.INFOSCREEN }, onSetup = { step = Step.SETUP }, onLogin = { step = Step.LOGIN })
        Step.JOIN -> JoinForm(vm, link, onLink = { link = it }, onBack = back)
        Step.INFOSCREEN -> InfoscreenPairing(vm, onBack = back)
        Step.SETUP -> SetupForm(vm, onBack = back)
        Step.LOGIN -> LoginForm(vm, onBack = back)
    }
}

@Composable
private fun Welcome(onJoin: () -> Unit, onInfoscreen: () -> Unit, onSetup: () -> Unit, onLogin: () -> Unit) {
    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Default.Home, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(72.dp))
        Spacer(Modifier.height(16.dp))
        Text("Familyplaner", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Text(
            "Euer Familienorganizer – privat auf eurem eigenen Server.",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 40.dp),
        )
        Button(onClick = onJoin, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Mit Einladung beitreten") }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onInfoscreen, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Als Infoscreen einrichten") }
        Spacer(Modifier.height(12.dp))
        val context = androidx.compose.ui.platform.LocalContext.current
        var isBaby by remember { mutableStateOf(false) }
        androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
            isBaby = de.reuschlerit.familyplaner.baby.BabyStore(context).role == de.reuschlerit.familyplaner.baby.BabyRole.BABY
            onPauseOrDispose { }
        }
        OutlinedButton(onClick = { context.startActivity(de.reuschlerit.familyplaner.baby.BabyActivity.setup(context)) }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text(if (isBaby) "👶 Babyfon öffnen" else "Als Babyfon einrichten")
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onSetup, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Neue Familie einrichten") }
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onLogin) { Text("Als Elternteil anmelden") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FormScaffold(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") } },
            )
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp).imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
private fun JoinForm(vm: OnboardingViewModel, link: JoinLink?, onLink: (JoinLink) -> Unit, onBack: () -> Unit) {
    var server by rememberSaveable(link) { mutableStateOf(link?.server ?: "") }
    var code by rememberSaveable(link) { mutableStateOf(link?.code?.let { InviteCodes.format(it) } ?: "") }
    var name by rememberSaveable { mutableStateOf("") }
    var color by rememberSaveable { mutableStateOf(FpColors.Member[2]) }

    val scanner = rememberLauncherForScan { text ->
        val parsed = JoinLink.parse(text)
        if (parsed != null) onLink(parsed)
    }

    FormScaffold("Familie beitreten", onBack) {
        Text("Ein Elternteil erzeugt in der App unter „Mehr → Mitglied einladen“ eine Einladungs-ID mit QR-Code.")
        OutlinedButton(onClick = scanner, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.QrCodeScanner, null)
            Spacer(Modifier.width(8.dp))
            Text("QR-Code scannen")
        }
        Text("oder von Hand eingeben:", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            server, { server = it }, label = { Text("Server-Adresse") }, placeholder = { Text("familie.beispiel.de") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        )
        OutlinedTextField(
            code,
            { v -> code = InviteCodes.format(v).take(9) },
            label = { Text("Einladungs-ID") }, placeholder = { Text("XXXX-XXXX") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            textStyle = MaterialTheme.typography.titleLarge,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii),
        )
        OutlinedTextField(name, { name = it.take(40) }, label = { Text("Dein Name") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            supportingText = { Text("Bei „Weiteres Gerät“ oder „Erneut einladen“ leer lassen – dann geht es mit dem bisherigen Konto weiter.") })
        Text("Deine Farbe")
        ColorPicker(color) { color = it }
        ErrorText(vm.error)
        Button(
            onClick = { vm.join(server, code, name.trim(), color) },
            enabled = !vm.busy && server.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { if (vm.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text("Beitreten") }
    }
}

/** 0.20.0: Für Rahmen und Tablets ohne Kamera – der Infoscreen zeigt den QR-Code, das Elternhandy scannt ihn. */
@Composable
private fun InfoscreenPairing(vm: OnboardingViewModel, onBack: () -> Unit) {
    var ips by remember { mutableStateOf(emptyList<String>()) }
    // WLAN kann erst später verbunden sein oder wechseln
    LaunchedEffect(Unit) { while (true) { ips = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { de.reuschlerit.familyplaner.pairing.localIps() }; delay(3_000) } }
    DisposableEffect(Unit) { onDispose { vm.stopPairing() } }
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    FormScaffold("Als Infoscreen einrichten", onBack) {
        if (ips.isEmpty()) {
            CircularProgressIndicator()
            Text("Warte auf das WLAN … Bitte dieses Gerät mit dem Heimnetz verbinden.")
        } else {
            val uri = remember(ips) { vm.startPairing(ips) }
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                de.reuschlerit.familyplaner.ui.components.QrCode(uri, 280.dp)
                Column(Modifier.widthIn(max = 460.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Auf dem Handy eines Elternteils:", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("1. Familyplaner öffnen → Mehr → Infoscreens")
                    Text("2. „QR-Code vom Infoscreen scannen“ antippen")
                    Text("3. Diesen Code scannen und einen Namen wählen")
                    Text("Handy und Infoscreen müssen im selben Heimnetz sein. IP-Adresse: ${ips.joinToString(" / ")}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (vm.busy) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Text("Wird verbunden …")
                    }
                    ErrorText(vm.error)
                }
            }
        }
    }
}

@Composable
private fun rememberLauncherForScan(onResult: (String) -> Unit): () -> Unit {
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let(onResult)
    }
    return {
        launcher.launch(
            ScanOptions()
                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                .setPrompt("Einladungs-QR-Code scannen")
                .setBeepEnabled(false)
                .setOrientationLocked(false),
        )
    }
}

@Composable
private fun SetupForm(vm: OnboardingViewModel, onBack: () -> Unit) {
    var server by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var family by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var pw by rememberSaveable { mutableStateOf("") }
    var pw2 by rememberSaveable { mutableStateOf("") }
    var color by rememberSaveable { mutableStateOf(FpColors.Member[0]) }

    FormScaffold("Neue Familie einrichten", onBack) {
        Text("Den Einrichtungs-Code zeigt das Installationsprogramm auf dem Server an (einmalig gültig).")
        OutlinedTextField(server, { server = it }, label = { Text("Server-Adresse") }, placeholder = { Text("familie.beispiel.de") }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        OutlinedTextField(code, { code = it.uppercase() }, label = { Text("Einrichtungs-Code") }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters))
        OutlinedTextField(family, { family = it }, label = { Text("Familienname") }, placeholder = { Text("Familie Müller") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(name, { name = it.take(40) }, label = { Text("Dein Name (z. B. Papa)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text("Deine Farbe")
        ColorPicker(color) { color = it }
        OutlinedTextField(email, { email = it }, label = { Text("E-Mail (für die Anmeldung)") }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        OutlinedTextField(pw, { pw = it }, label = { Text("Passwort (mind. 10 Zeichen)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        OutlinedTextField(pw2, { pw2 = it }, label = { Text("Passwort wiederholen") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        ErrorText(vm.error)
        Button(
            onClick = { vm.setup(server, code, family, name.trim(), email, pw, pw2, color) },
            enabled = !vm.busy && listOf(server, code, family, name, email, pw).all { it.isNotBlank() },
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { if (vm.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text("Familie anlegen") }
    }
}

@Composable
private fun LoginForm(vm: OnboardingViewModel, onBack: () -> Unit) {
    var server by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var pw by rememberSaveable { mutableStateOf("") }
    FormScaffold("Anmelden", onBack) {
        Text("Für Eltern mit E-Mail und Passwort, z. B. auf einem neuen Handy oder Tablet.")
        OutlinedTextField(server, { server = it }, label = { Text("Server-Adresse") }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        OutlinedTextField(email, { email = it }, label = { Text("E-Mail") }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        OutlinedTextField(pw, { pw = it }, label = { Text("Passwort") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        ErrorText(vm.error)
        Button(
            onClick = { vm.login(server, email, pw) },
            enabled = !vm.busy && server.isNotBlank() && email.isNotBlank() && pw.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { if (vm.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text("Anmelden") }
    }
}

/** Nach dem Beitritt: wartet, bis ein Elternteil zustimmt. */
@Composable
fun WaitingForApprovalScreen(name: String, vm: OnboardingViewModel = hiltViewModel()) {
    var rejected by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.pollLoop { rejected = true } }
    Column(
        Modifier.fillMaxSize().padding(32.dp).systemBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (!rejected) {
            CircularProgressIndicator()
            Spacer(Modifier.height(24.dp))
            Text("Hallo $name!", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Ein Elternteil muss deinen Beitritt noch bestätigen. Das geht in der App unter „Mehr → Beitrittsanfragen“.",
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 12.dp),
            )
        } else {
            Text("Der Beitritt wurde abgelehnt.", style = MaterialTheme.typography.titleLarge)
        }
        Spacer(Modifier.height(24.dp))
        TextButton(onClick = { vm.cancelPending() }) { Text(if (rejected) "Zurück" else "Abbrechen") }
    }
}
