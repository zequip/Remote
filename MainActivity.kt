package com.example.irremote

import android.content.Context
import android.hardware.ConsumerIrManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

// Placeholder NEC commands. They are GUESSES until you find your projector's real codes
// with the "Find codes" section in the app.
val BUTTONS = listOf(
    "Power" to 0x08, "Source" to 0x09, "Menu" to 0x0A,
    "Back" to 0x0B, "Up" to 0x0C, "Home" to 0x0D,
    "Left" to 0x0E, "OK" to 0x10, "Right" to 0x0F,
    "Vol-" to 0x12, "Down" to 0x14, "Vol+" to 0x11,
)

fun nec(addr: Int, cmd: Int): IntArray {
    val data = (addr and 0xFF) or ((addr.inv() and 0xFF) shl 8) or
            ((cmd and 0xFF) shl 16) or ((cmd.inv() and 0xFF) shl 24)
    val p = mutableListOf(9000, 4500)
    for (i in 0 until 32) {
        p += 560
        p += if ((data shr i) and 1 == 1) 1690 else 560
    }
    p += 560
    return p.toIntArray()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { Surface { App(this) } } }
    }
}

@Composable
fun App(ctx: Context) {
    val ir = remember { ctx.getSystemService(Context.CONSUMER_IR_SERVICE) as ConsumerIrManager }
    val prefs = remember { ctx.getSharedPreferences("ir", Context.MODE_PRIVATE) }
    var addr by remember { mutableStateOf(prefs.getString("addr", "00")!!) }
    val cmds = remember {
        mutableStateMapOf<String, String>().apply {
            BUTTONS.forEach { (n, d) -> put(n, prefs.getString("c_$n", "%02X".format(d))!!) }
        }
    }
    var edit by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var scanMode by remember { mutableStateOf("addr") }   // "addr" or "cmd"
    var target by remember { mutableStateOf("Power") }    // button that "cmd" scan assigns to
    var idx by remember { mutableStateOf(0) }

    fun hex(s: String) = s.trim().toIntOrNull(16)?.and(0xFF) ?: 0
    fun send(a: Int, c: Int) {
        if (ir.hasIrEmitter()) ir.transmit(38000, nec(a, c)) else status = "No IR emitter on this phone"
    }
    fun tryIdx(i: Int) {
        idx = ((i % 256) + 256) % 256
        val a = if (scanMode == "addr") idx else hex(addr)
        val c = if (scanMode == "addr") hex(cmds["Power"]!!) else idx
        send(a, c)
        status = "Sent address %02X, command %02X".format(a, c)
    }
    fun keep() {
        if (scanMode == "addr") {
            addr = "%02X".format(idx); prefs.edit().putString("addr", addr).apply()
        } else {
            cmds[target] = "%02X".format(idx); prefs.edit().putString("c_$target", cmds[target]).apply()
        }
        status = "Saved %02X".format(idx)
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).systemBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Gadnic G-100PRO remote", style = MaterialTheme.typography.titleLarge)
        if (!ir.hasIrEmitter()) Text("This phone has no IR emitter.", color = MaterialTheme.colorScheme.error)

        OutlinedTextField(
            addr, { addr = it.take(2); prefs.edit().putString("addr", addr).apply() },
            label = { Text("NEC address (hex)") }, singleLine = true, modifier = Modifier.fillMaxWidth()
        )

        BUTTONS.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (n, _) ->
                    if (edit) OutlinedTextField(
                        cmds[n]!!, { cmds[n] = it.take(2); prefs.edit().putString("c_$n", cmds[n]).apply() },
                        label = { Text(n) }, singleLine = true, modifier = Modifier.weight(1f)
                    ) else Button(
                        { send(hex(addr), hex(cmds[n]!!)) },
                        Modifier.weight(1f).height(56.dp)
                    ) { Text(n) }
                }
            }
        }
        OutlinedButton({ edit = !edit }, Modifier.fillMaxWidth()) { Text(if (edit) "Done editing" else "Edit codes") }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Text("Find codes", style = MaterialTheme.typography.titleMedium)
        Text("Point the phone at the projector, step through codes, and tap Keep when it reacts.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(scanMode == "addr", { scanMode = "addr"; idx = 0 }, { Text("Scan address") })
            FilterChip(scanMode == "cmd", { scanMode = "cmd"; idx = 0 }, { Text("Scan command") })
        }
        if (scanMode == "cmd") {
            OutlinedButton({
                target = BUTTONS[(BUTTONS.indexOfFirst { it.first == target } + 1) % BUTTONS.size].first
            }) { Text("Assign to: $target (tap to change)") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ tryIdx(idx - 1) }) { Text("Prev") }
            Button({ tryIdx(idx + 1) }) { Text("Next") }
            FilledTonalButton({ keep() }) { Text("Keep") }
        }
        Text(status)
        Text(
            "Address scan sends the Power command at each address. Command scan keeps your address and tries every command.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
