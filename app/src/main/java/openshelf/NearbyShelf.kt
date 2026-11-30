package openshelf

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.*
import kotlinx.coroutines.*
import ph.edu.openshelf.data.*
import java.io.*

private const val service = "openshelf.app.books.v1"
private const val maxBookBytes = 64L * 1024 * 1024

private fun permissions(): Array<String> = buildList {
    if (Build.VERSION.SDK_INT <= 32) {
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        add(Manifest.permission.ACCESS_FINE_LOCATION)
    }
    if (Build.VERSION.SDK_INT >= 31) {
        add(Manifest.permission.BLUETOOTH_ADVERTISE)
        add(Manifest.permission.BLUETOOTH_SCAN)
        add(Manifest.permission.BLUETOOTH_CONNECT)
    }
    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.NEARBY_WIFI_DEVICES)
}.toTypedArray()

private class NearbySession(val context: Context, val s: S, val scope: CoroutineScope) {
    val api = Nearby.getConnectionsClient(context)
    val devices = mutableStateMapOf<String,String>()
    var message by mutableStateOf("")
    var confirmation by mutableStateOf("")
    var peer by mutableStateOf("")
    var connected by mutableStateOf(false)
    var receiving by mutableStateOf(false)
    var total by mutableLongStateOf(0L)
    var transferred by mutableLongStateOf(0L)
    var busy by mutableStateOf(false)
    private var closed = false
    private var stream: InputStream? = null
    private var receiveStream: InputStream? = null
    private var awaitingReceipt: String? = null

    fun close() {
        closed = true
        api.stopDiscovery()
        api.stopAdvertising()
        api.stopAllEndpoints()
        stream?.close()
        receiveStream?.close()
    }

    private val payloads = object : PayloadCallback() {
        override fun onPayloadReceived(endpoint: String, payload: Payload) {
            if (closed || endpoint != peer || !connected) return
            if (!receiving) {
                val reply = payload.asBytes()?.decodeToString() ?: return
                if (awaitingReceipt != null && reply == "saved:$awaitingReceipt") {
                    message = "The other phone saved the book."
                    awaitingReceipt = null
                    busy = false
                    stream?.close()
                    stream = null
                } else if (reply == "declined") {
                    message = "The receiver could not import this book."
                    busy = false
                    awaitingReceipt = null
                    stream?.close()
                    stream = null
                }
                return
            }
            val input = payload.asStream()?.asInputStream() ?: return
            if (busy) { input.close(); return }
            busy = true
            total = 0; transferred = 0
            receiveStream = input
            scope.launch {
                try {
                    val book = withContext(Dispatchers.IO) {
                        DataInputStream(BufferedInputStream(input)).use { data ->
                            val frame = TransferFrame.readHeader(data)
                            val header = frame.key
                            val fields = header.split(':')
                            val offer = s.data.backend.resolveShare(BookReference(fields[0], fields[1]), fields[2])
                            require(offer.key == header) { "Edition verification failed." }
                            s.data.backend.rememberBooks(listOf(offer))
                            withContext(Dispatchers.Main) { total = frame.length }
                            val length = frame.length
                            require(length in 1..maxBookBytes && length < context.cacheDir.usableSpace)
                            val temp = File.createTempFile("incoming-", ".part", context.cacheDir)
                            try {
                                temp.outputStream().use { output ->
                                    frame.receive(data,output)
                                }
                                s.data.backend.receive(offer,temp)
                            } finally { temp.delete() }
                            offer
                        }
                    }
                    s.register(listOf(book))
                    api.sendPayload(endpoint, Payload.fromBytes("saved:${book.key}".toByteArray()))
                    message = "Saved ${book.title} to My library. ${book.author} · ${book.rights}"
                    s.data.refresh()
                } catch (e: Exception) {
                    message = e.message ?: "Transfer failed."
                    api.sendPayload(endpoint, Payload.fromBytes("declined".toByteArray()))
                } finally { busy = false; receiveStream = null }
            }
        }
        override fun onPayloadTransferUpdate(endpoint: String, update: PayloadTransferUpdate) {
            if (closed || endpoint != peer) return
            if (update.status == PayloadTransferUpdate.Status.FAILURE || update.status == PayloadTransferUpdate.Status.CANCELED) {
                message = "Transfer stopped. Reconnect and try again."
                busy = false
                awaitingReceipt = null
                stream?.close()
                stream = null
            } else if (busy && update.status == PayloadTransferUpdate.Status.IN_PROGRESS) {
                transferred = update.bytesTransferred
                message = "${update.bytesTransferred / 1024} KB transferred"
            }
        }
    }
    fun callback(): PayloadCallback = payloads
    val lifecycle = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(id: String, info: ConnectionInfo) {
            if (closed || (peer.isNotEmpty() && peer != id)) { api.rejectConnection(id); return }
            peer = id
            confirmation = "Compare code ${info.authenticationDigits} with ${info.endpointName}."
            message = ""
        }
        override fun onConnectionResult(id: String, resolution: ConnectionResolution) {
            if (closed || id != peer) return
            connected = resolution.status.isSuccess
            if (connected) { api.stopAdvertising(); api.stopDiscovery() } else peer = ""
            message = if (connected) "Connected. Keep both phones on this screen." else "Connection declined or unavailable."
        }
        override fun onDisconnected(id: String) {
            if (id == peer) {
                connected = false; busy = false; peer = ""; confirmation = ""
                message = "Phone disconnected."
                stream?.close(); stream = null; receiveStream?.close(); receiveStream = null
            }
        }
    }

    fun start(asReceiver: Boolean) {
        if (peer.isNotEmpty()) return
        api.stopAdvertising(); api.stopDiscovery(); devices.clear()
        receiving = asReceiver
        message = if (asReceiver) "Waiting for a nearby sender…" else "Looking for a receiving phone…"
        val strategy = Strategy.P2P_POINT_TO_POINT
        val task = if (asReceiver) api.startAdvertising(Build.MODEL, service, lifecycle,
            AdvertisingOptions.Builder().setStrategy(strategy).build())
        else api.startDiscovery(service, object : EndpointDiscoveryCallback() {
            override fun onEndpointFound(id: String, info: DiscoveredEndpointInfo) { devices[id] = info.endpointName }
            override fun onEndpointLost(id: String) { devices.remove(id) }
        }, DiscoveryOptions.Builder().setStrategy(strategy).build())
        task.addOnFailureListener { message = it.localizedMessage ?: "Enable Bluetooth and Wi-Fi, then retry." }
    }

    fun send(book: BookOffer, record: DownloadRecord) {
        if (busy || receiving || !connected || !book.canShare || record.systemId < 0) return
        val file = File(record.path)
        if (!file.isFile || file.length() !in 1..maxBookBytes) { message = "File missing or larger than 64 MB."; return }
        busy = true
        total = file.length(); transferred = 0
        val target = peer
        scope.launch {
            try {
                val input = withContext(Dispatchers.IO) {
                    val verified = s.data.backend.verifySend(book, record)
                    TransferFrame.open(verified.key, file)
                }
                if (closed || !connected || target != peer) {
                    input.close()
                    busy = false
                    return@launch
                }
                stream = input
                awaitingReceipt = book.key
                api.sendPayload(target, Payload.fromStream(input)).addOnFailureListener {
                    input.close()
                    busy = false
                    awaitingReceipt = null
                    message = "Could not send the file."
                }
            } catch (e: CancellationException) { busy = false; throw e }
            catch (e: Exception) {
                busy = false
                message = e.message ?: "Rights or file could not be verified."
            }
        }
    }
}

@Composable
fun NearbyScreen(s: S) = Page(s,"Nearby sharing") {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val session = remember { NearbySession(ctx.applicationContext,s,scope) }
    DisposableEffect(session) { onDispose { session.close() } }
    var receiver by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (permissions().all { ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) session.start(receiver)
        else session.message = "Nearby devices permission is required to discover another phone."
    }
    fun start(receive: Boolean) {
        receiver = receive
        if (permissions().any { ctx.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) ask.launch(permissions())
        else session.start(receive)
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    if (!session.connected && session.peer.isEmpty()) {
        Btn("Find a receiving phone") { start(false) }
        Btn("Receive books on this phone") { start(true) }
        session.devices.forEach { (id,name) -> Btn("Connect to $name") {
            session.api.requestConnection(Build.MODEL,id,session.lifecycle).addOnFailureListener {
                session.message = "Could not connect to this phone."
            }
        } }
    }
    if (session.confirmation.isNotEmpty()) {
        Note("Confirm the other phone",session.confirmation)
        Btn("Codes match · Accept") {
            session.confirmation = ""
            session.api.acceptConnection(session.peer,session.callback()).addOnFailureListener { session.message = "Connection failed." }
        }
        Btn("Decline") { session.api.rejectConnection(session.peer); session.confirmation = ""; session.peer = "" }
    }
    if (session.connected && !session.receiving && !session.busy) {
        val selection = s.activeCollection?.books ?: s.downloadedBooks
        val eligible = selection.map(s::offer).distinctBy { it.key }.mapNotNull { b ->
            s.data.records.find { it.key == b.key && it.status == "ready" && it.systemId >= 0 && b.canShare }?.let { b to it }
        }
        if (eligible.isEmpty()) Foot("Download a redistributable edition such as Think Python before sending.")
        eligible.forEach { (book, record) ->
            Foot("${book.author} · ${book.rights} · ${book.url} · Original file only; non-commercial sharing.")
            Btn("Send ${book.title}") { session.send(book,record) }
        }
    }
    if (session.busy) {
        if (session.total > 0) Progress((session.transferred.toFloat() / session.total).coerceIn(0f,1f))
        else androidx.compose.material3.LinearProgressIndicator()
    }
    if (session.message.isNotBlank()) Foot(session.message)
    }
}
