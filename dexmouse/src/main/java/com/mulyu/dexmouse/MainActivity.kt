package com.mulyu.dexmouse

import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.IBinder
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import com.mulyu.dexmouse.shizuku.IMouseService
import com.mulyu.dexmouse.shizuku.MouseUserService
import rikka.shizuku.Shizuku

class MainActivity : ComponentActivity() {
    private var mouseService: IMouseService? = null
    private val requestCode = 7821
    private val args by lazy {
        Shizuku.UserServiceArgs(ComponentName(packageName, MouseUserService::class.java.name))
            .daemon(false).processNameSuffix("dexmouse").debuggable(BuildConfig.DEBUG).version(2)
    }
    private val connection = object : android.content.ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            mouseService = IMouseService.Stub.asInterface(binder)
            Toast.makeText(this@MainActivity, "DeX Mouse helper connected", Toast.LENGTH_SHORT).show()
        }
        override fun onServiceDisconnected(name: ComponentName?) { mouseService = null }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                var node by remember { mutableStateOf("/dev/input/eventX") }
                var status by remember { mutableStateOf("Not connected") }
                var mouseMode by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    while (true) {
                        val helper = mouseService
                        if (helper != null) {
                            mouseMode = runCatching { helper.isMouseMode() }.getOrDefault(mouseMode)
                        }
                        delay(300)
                    }
                }
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("DeX Mouse", style = MaterialTheme.typography.headlineMedium)
                        Text("Turn your Xbox controller into a real Android mouse. Shizuku is used to inject mouse events into the system input stack.")
                        OutlinedTextField(
                            value = node,
                            onValueChange = { node = it },
                            label = { Text("Controller event node") },
                            supportingText = { Text("Example: /dev/input/event7. We'll add automatic detection after the first device test.") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("Status: $status")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Mouse mode", style = MaterialTheme.typography.titleMedium)
                                Text(if (mouseMode) "Controller acts as a mouse" else "Controller stays in game mode")
                            }
                            Switch(
                                checked = mouseMode,
                                onCheckedChange = { enabled ->
                                    val helper = mouseService
                                    if (helper == null) {
                                        status = "Connect Shizuku first"
                                    } else {
                                        helper.setMouseMode(enabled)
                                        mouseMode = enabled
                                        status = if (enabled) "Mouse mode enabled" else "Game mode enabled"
                                    }
                                }
                            )
                        }
                        Button(onClick = {
                            if (!Shizuku.pingBinder()) {
                                status = "Start Shizuku first"
                                return@Button
                            }
                            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                                Shizuku.requestPermission(requestCode)
                                status = "Waiting for Shizuku permission"
                            } else {
                                bindHelper()
                                status = "Connecting to shell helper…"
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Connect Shizuku") }
                        Button(onClick = {
                            val helper = mouseService
                            if (helper == null) { status = "Connect Shizuku first"; return@Button }
                            val register = """{"id":1,"command":"register","name":"DeX Mouse","vid":1118,"pid":736,"bus":"usb","configuration":[{"type":"UI_SET_EVBIT","data":[1,2]},{"type":"UI_SET_KEYBIT","data":[272,273]},{"type":"UI_SET_RELBIT","data":[0,1,8]}],"abs_info":[]}"""
                            status = if (helper.startMouse(register)) "Virtual mouse ready" else "Could not create virtual mouse"
                        }, modifier = Modifier.fillMaxWidth()) { Text("Create virtual mouse") }
                        Button(onClick = {
                            val helper = mouseService
                            if (helper == null) {
                                status = "Connect Shizuku first"
                            } else {
                                helper.inject("""{"id":1,"command":"inject","events":[2,0,120,2,1,0,0,0,0]}""")
                                status = "Sent a 120px mouse test — check the cursor"
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Test cursor (move right)") }
                        Button(onClick = {
                            val helper = mouseService
                            val started = helper?.startMonitor(node) == true
                            if (started) mouseMode = true
                            status = if (started) "Controller monitor running" else "Monitor failed — check event node and permissions"
                        }, modifier = Modifier.fillMaxWidth()) { Text("Start controller") }
                        OutlinedButton(onClick = {
                            mouseService?.stopMonitor()
                            mouseMode = false
                            status = "Controller monitor stopped"
                        }, modifier = Modifier.fillMaxWidth()) { Text("Stop mouse mode") }
                        Text("Controls: left stick = cursor · A/LB = left click · B/RB = right click · hold L3 for 700 ms to toggle · triggers = scroll")
                        Text("Prototype note: select the Xbox controller's /dev/input/event node. We'll add automatic device discovery after validating the event format on your S24.")
                    }
                }
            }
        }
        Shizuku.addRequestPermissionResultListener { code, result ->
            if (code == requestCode && result == PackageManager.PERMISSION_GRANTED) bindHelper()
        }
    }

    private fun bindHelper() {
        runCatching { Shizuku.bindUserService(args, connection) }
            .onFailure { Toast.makeText(this, it.message ?: "Bind failed", Toast.LENGTH_LONG).show() }
    }

    override fun onDestroy() {
        runCatching { mouseService?.destroy() }
        runCatching { Shizuku.unbindUserService(args, connection, true) }
        super.onDestroy()
    }
}
