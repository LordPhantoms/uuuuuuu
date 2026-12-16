package com.agon.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import com.agon.app.data.RedDeskStore
import com.agon.app.data.RemoteApi
import com.agon.app.data.RemoteRequest
import com.agon.app.ui.theme.AgonAppTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Red = Color(0xFFFF2929)
private val Black = Color(0xFF080808)
private val Panel = Color(0xFF171717)
private val Muted = Color(0xFFA0A0A0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AgonAppTheme(darkTheme = true) { RedDeskApp() } }
    }
}

@Composable
private fun RedDeskApp() {
    val context = LocalContext.current
    val store = remember { RedDeskStore(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var loaded by remember { mutableStateOf(false) }
    var onboarded by remember { mutableStateOf(false) }
    var installId by remember { mutableStateOf("") }
    var deviceId by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var server by remember { mutableStateOf("") }
    var tab by remember { mutableIntStateOf(0) }
    var target by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(listOf<String>()) }
    var history by remember { mutableStateOf(listOf<String>()) }
    var requests by remember { mutableStateOf(listOf<RemoteRequest>()) }
    var online by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val api = remember(server) { RemoteApi(server) }

    LaunchedEffect(Unit) {
        val state = store.load()
        onboarded = state.onboarded
        installId = state.installId
        deviceId = state.publicId
        token = state.credential
        server = state.server
        saved = state.saved
        history = state.history
        loaded = true
    }
    LaunchedEffect(loaded, onboarded, server, token) {
        if (!loaded || !onboarded || server.isBlank()) return@LaunchedEffect
        while (true) {
            try {
                if (token.isBlank()) {
                    val registration = api.register(installId)
                    deviceId = registration.first
                    token = registration.second
                    store.saveRegistration(deviceId, token)
                }
                requests = api.status(deviceId, token).first
                online = true
                message = ""
            } catch (e: Exception) {
                online = false
                message = e.message ?: "Server connection failed"
            }
            delay(4000)
        }
    }

    fun launchAction(action: suspend () -> Unit) {
        scope.launch {
            busy = true
            try { action(); message = "Done" }
            catch (e: Exception) { message = e.message ?: "Request failed" }
            finally { busy = false }
        }
    }

    if (!loaded) {
        Box(Modifier.fillMaxSize().background(Black), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Red)
        }
        return
    }
    if (!onboarded) {
        Column(Modifier.fillMaxSize().background(Black).padding(28.dp), verticalArrangement = Arrangement.Center) {
            Text("RED", color = Red, fontSize = 34.sp, fontWeight = FontWeight.Black)
            Text("DESK", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Black)
            Spacer(Modifier.height(20.dp))
            Text("Secure connections start with permission.", color = Color.White, fontSize = 20.sp)
            Spacer(Modifier.height(12.dp))
            Text("This prototype supports device registration and connection requests only. Approving a request does not start screen sharing or remote control.", color = Muted)
            Spacer(Modifier.height(24.dp))
            Button(onClick = { scope.launch { store.completeOnboarding(); onboarded = true } }, colors = ButtonDefaults.buttonColors(containerColor = Red), modifier = Modifier.fillMaxWidth()) {
                Text("Get started")
            }
            Text("Made with ♥ by ItzCyrus", color = Muted, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 24.dp))
        }
        return
    }

    Scaffold(
        containerColor = Black,
        topBar = {
            Column(Modifier.fillMaxWidth().background(Black).padding(horizontal = 22.dp, vertical = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("RED", color = Red, fontWeight = FontWeight.Black, fontSize = 23.sp)
                    Text("DESK", color = Color.White, fontWeight = FontWeight.Black, fontSize = 23.sp)
                    Spacer(Modifier.weight(1f))
                    Text(if (online) "● ONLINE" else "● OFFLINE", color = if (online) Color(0xFF42D79B) else Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Text(listOf("Workspace", "Devices", "File transfer", "History", "Settings")[tab], color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text("Secure access starts with permission.", color = Muted, fontSize = 12.sp)
            }
        },
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF101010)) {
                listOf("Home", "Devices", "Transfer", "History", "Settings").forEachIndexed { index, label ->
                    NavigationBarItem(selected = tab == index, onClick = { tab = index }, icon = { Text(listOf("⌂", "▣", "⇄", "◷", "⚙")[index], fontSize = 20.sp) }, label = { Text(label, fontSize = 9.sp) }, colors = NavigationBarItemDefaults.colors(selectedIconColor = Red, selectedTextColor = Red, indicatorColor = Color(0xFF3B1111), unselectedIconColor = Muted, unselectedTextColor = Muted))
                }
            }
        }
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            when (tab) {
                0 -> {
                    item {
                        CardBlock {
                            Text("THIS DEVICE", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text(deviceId.ifBlank { "Not registered" }, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black)
                            Text(if (online) "Ready for incoming requests" else "Configure your server to connect", color = Muted, fontSize = 12.sp)
                        }
                    }
                    item {
                        CardBlock {
                            Text("QUICK CONNECT", color = Red, fontWeight = FontWeight.Bold)
                            OutlinedTextField(target, { target = it.filter(Char::isDigit).take(9) }, label = { Text("9-digit device ID") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                            Button(onClick = {
                                launchAction {
                                    val req = api.request(deviceId, token, target)
                                    requests = listOf(req) + requests
                                    history = listOf("Requested connection to $target") + history
                                    store.saveHistory(history)
                                    message = "Request sent. Waiting for approval."
                                }
                            }, enabled = online && !busy && target.length == 9 && target != deviceId, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Red)) {
                                Text(if (busy) "Please wait…" else "Request connection")
                            }
                            Text("The other device must explicitly approve the request.", color = Muted, fontSize = 12.sp)
                        }
                    }
                    item { CardBlock { Text("SECURITY", color = Red, fontWeight = FontWeight.Bold); Text("An ID is not a password. No unattended access. You can reject or revoke requests at any time.", color = Color.White) } }
                    item { Text("Recent connection requests", color = Color.White, fontWeight = FontWeight.Bold) }
                    items(requests.take(5), key = { it.id }) { RequestCard(it, deviceId, token, api, busy, ::launchAction) }
                }
                1 -> {
                    item {
                        CardBlock {
                            Text("SAVE A DEVICE", color = Red, fontWeight = FontWeight.Bold)
                            OutlinedTextField(target, { target = it.filter(Char::isDigit).take(9) }, label = { Text("9-digit device ID") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                            Button(onClick = { saved = (saved + target).distinct(); scope.launch { store.saveDevices(saved) }; target = "" }, enabled = target.length == 9 && target != deviceId, colors = ButtonDefaults.buttonColors(containerColor = Red)) { Text("Save device") }
                        }
                    }
                    if (saved.isEmpty()) item { CardBlock { Text("No saved devices yet", color = Muted) } }
                    items(saved) { id ->
                        CardBlock {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(id, color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                TextButton(onClick = { target = id; tab = 0 }) { Text("Connect", color = Red) }
                                TextButton(onClick = { saved = saved - id; scope.launch { store.saveDevices(saved) } }) { Text("Remove", color = Muted) }
                            }
                        }
                    }
                }
                2 -> item {
                    CardBlock {
                        Text("FILE TRANSFER NOT AVAILABLE", color = Red, fontWeight = FontWeight.Bold)
                        Text("Encrypted peer-to-peer file transfer has not been implemented or tested. No files are uploaded or shared in this prototype.", color = Color.White)
                    }
                }
                3 -> {
                    if (history.isEmpty() && requests.isEmpty()) item { CardBlock { Text("No activity yet", color = Muted) } }
                    items(requests) { req -> CardBlock { Text("${req.source} → ${req.target}", color = Color.White, fontWeight = FontWeight.Bold); Text("Status: ${req.status}", color = Muted) } }
                    items(history) { entry -> CardBlock { Text(entry, color = Color.White) } }
                    if (history.isNotEmpty()) item { TextButton(onClick = { history = emptyList(); scope.launch { store.saveHistory(history) } }) { Text("Clear local history", color = Red) } }
                }
                4 -> {
                    item {
                        CardBlock {
                            Text("SERVER CONFIGURATION", color = Red, fontWeight = FontWeight.Bold)
                            var serverInput by remember(server) { mutableStateOf(server) }
                            OutlinedTextField(serverInput, { serverInput = it.trim() }, label = { Text("Server URL") }, placeholder = { Text("https://your-server.example") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Text("Use HTTPS in production. HTTP should only be used on a trusted local network.", color = Muted, fontSize = 12.sp)
                            Button(onClick = { scope.launch { server = serverInput.trimEnd('/'); deviceId = ""; token = ""; online = false; store.setServer(server) } }, enabled = serverInput.startsWith("http://") || serverInput.startsWith("https://"), colors = ButtonDefaults.buttonColors(containerColor = Red)) { Text("Save server") }
                        }
                    }
                    item { CardBlock { Text("ABOUT REDDESK  •  VERSION 1.0", color = Red, fontWeight = FontWeight.Bold); Text("This early build provides consent-based connection signaling, not remote desktop control. Screen capture, remote input, audio and file transfer are not implemented.", color = Color.White); Text("Made with ♥ by ItzCyrus", color = Red, fontWeight = FontWeight.SemiBold) } }
                }
            }
            if (message.isNotBlank()) item { Text(message, color = if (message == "Done") Color(0xFF42D79B) else Muted, fontSize = 12.sp) }
        }
    }
}

@Composable
private fun CardBlock(content: @Composable ColumnScope.() -> Unit) {
    Surface(color = Panel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth(), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF282828))) {
        Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(11.dp), content = content)
    }
}

@Composable
private fun RequestCard(
    request: RemoteRequest,
    deviceId: String,
    token: String,
    api: RemoteApi,
    busy: Boolean,
    launchAction: (suspend () -> Unit) -> Unit
) {
    CardBlock {
        Text("Connection request", color = Color.White, fontWeight = FontWeight.Bold)
        Text("${request.source} → ${request.target}  •  ${request.status.uppercase()}", color = Muted, fontSize = 12.sp)
        if (request.target == deviceId && request.status == "pending") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { launchAction { api.decide(request.id, deviceId, token, true) } }, enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = Red)) { Text("Approve") }
                OutlinedButton(onClick = { launchAction { api.decide(request.id, deviceId, token, false) } }, enabled = !busy) { Text("Reject") }
            }
        }
        if (request.status == "approved" || request.status == "pending") {
            Text("Approval enables signaling only; no screen is shared.", color = Muted, fontSize = 12.sp)
            TextButton(onClick = { launchAction { api.disconnect(request.id, deviceId, token) } }, enabled = !busy) { Text("Revoke / disconnect", color = Red) }
        }
    }
}
