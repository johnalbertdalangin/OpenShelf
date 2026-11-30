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

private const val service = "openshelf.app.books.v2"
private val collectionSources = setOf("gutendex", "archive", "openstax", "standardebooks", "greenteapress", "googlebooks")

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
        private set
    var connected by mutableStateOf(false)
        private set
    var receiving by mutableStateOf(false)
        private set
    var total by mutableLongStateOf(0L)
        private set
    var transferred by mutableLongStateOf(0L)
        private set
    var busy by mutableStateOf(false)
        private set
    var receivedList by mutableStateOf<CollectionPreview?>(null)
        private set
    private var closed = false
    private var started = false
    private var generation = 0L
    private var connectionGeneration = 0L
    private var job: Job? = null
    private var timer: Job? = null
    private var connectionTimer: Job? = null
    private var stream: InputStream? = null
    private var transferId: Long? = null
    private var receipt: String? = null
    private var isList = false
    private var lastProgress = 0L
    private var waitingForReceipt = false
    private val idleMillis = 120_000L
    private val receiptMillis = 180_000L

    private fun current(epoch: Long, endpoint: String) = !closed && connected && generation == epoch && peer == endpoint
    private fun finish(status: String, cancel: Boolean = false) {
        generation++
        timer?.cancel(); timer = null
        if (cancel) {
            transferId?.let { api.cancelPayload(it) }
            job?.cancel()
        }
        job = null
        runCatching { stream?.close() }; stream = null
        transferId = null; receipt = null; isList = false; waitingForReceipt = false
        busy = false; total = 0; transferred = 0; lastProgress = 0
        message = status
    }
    private fun watch(epoch: Long, endpoint: String, timeout: Long, status: String) {
        timer?.cancel()
        timer = scope.launch {
            delay(timeout)
            if (current(epoch, endpoint) && busy) {
                // Stop stale callbacks and any blocked pipe before reconnecting.
                resetConnection(status, restart = true)
            }
        }
    }
    private fun begin(endpoint: String): Long {
        generation++
        busy = true; total = 0; transferred = 0; lastProgress = 0; waitingForReceipt = false
        val epoch = generation
        watch(epoch, endpoint, idleMillis, "Transfer timed out. Reconnecting…")
        return epoch
    }
    private fun resetConnection(status: String, restart: Boolean) {
        val old = peer
        connectionGeneration++
        connected = false; peer = ""; confirmation = ""
        connectionTimer?.cancel(); connectionTimer = null
        finish(status, cancel = true)
        if (old.isNotEmpty()) api.disconnectFromEndpoint(old)
        if (restart && started && !closed) {
            start(receiving)
            message = status + " " + if (receiving) "Waiting for sender." else "Finding receivers."
        }
    }
    fun cancelTransfer() = resetConnection("Transfer cancelled.", restart = true)
    fun close() {
        closed = true; started = false
        resetConnection("Closed.", restart = false)
        api.stopDiscovery(); api.stopAdvertising(); api.stopAllEndpoints()
    }
    fun sendList(name: String, books: List<Book>) {
        if (closed || busy || receiving || !connected) return
        val target = peer
        try {
            val refs = books.map { book -> s.offer(book).let { BookReference(it.source, it.editionId) } }.distinct()
            require(refs.size in 1..30) { "Reading lists support 1 to 30 unique books, just like Share Link." }
            val link = CollectionLinks.encode(CollectionPreview(name, refs))
            CollectionLinks.decode(link, collectionSources)
            val token = java.util.UUID.randomUUID().toString()
            val payload = Payload.fromBytes("collection:$token:$link".toByteArray(Charsets.UTF_8))
            val epoch = begin(target)
            isList = true; receipt = token; transferId = payload.id
            message = "Sending reading list…"
            api.sendPayload(target, payload).addOnFailureListener {
                if (current(epoch, target)) finish("Could not send the reading list. Try again.", cancel = true)
            }
        } catch (e: Exception) {
            finish(e.message ?: "Reading list could not be shared.", cancel = true)
        }
    }
    fun openReceivedList() {
        val preview = receivedList ?: return
        receivedList = null; s.preview = preview; s.previewError = ""; s.go(Route.Preview)
    }
    private fun reply(endpoint: String, text: String) {
        api.sendPayload(endpoint, Payload.fromBytes(text.toByteArray(Charsets.UTF_8)))
    }
    private fun payloads(cycle: Long) = object : PayloadCallback() {
        override fun onPayloadReceived(endpoint: String, payload: Payload) {
            if (closed || cycle != connectionGeneration || endpoint != peer || !connected) {
                payload.asStream()?.asInputStream()?.let { runCatching { it.close() } }
                return
            }
            val bytes = payload.asBytes()
            if (!receiving) {
                val text = bytes?.decodeToString() ?: return
                val token = receipt ?: return
                if (isList) {
                    if (text == "collection-received:$token") finish("Reading list received. The other phone can open and save it.")
                    else if (text == "collection-declined:$token") finish("The receiver could not accept the reading list.")
                } else {
                    if (text == "saved:$transferId:$token") finish("The other phone saved the book.")
                    else if (text == "declined:$transferId") finish("The receiver could not verify or save the book.", cancel = true)
                }
                return
            }
            if (bytes != null) {
                if (bytes.size > 8300) return
                val text = bytes.decodeToString()
                if (!text.startsWith("collection:")) return
                val body = text.removePrefix("collection:")
                val token = body.substringBefore(':')
                if (!token.matches(Regex("[a-f0-9-]{36}"))) return
                val preview = if (busy || receivedList != null) null else runCatching {
                    CollectionLinks.decode(body.substringAfter(':', ""), collectionSources)
                }.getOrNull()
                if (preview != null) {
                    receivedList = preview
                    message = "Received ${preview.name} (${preview.books.size} books). Open to save and download eligible books."
                    reply(endpoint, "collection-received:$token")
                } else reply(endpoint, "collection-declined:$token")
                return
            }
            val input = payload.asStream()?.asInputStream() ?: return
            if (busy) { runCatching { input.close() }; api.cancelPayload(payload.id); reply(endpoint, "declined:${payload.id}"); return }
            val epoch = begin(endpoint)
            val id = payload.id
            transferId = id; stream = input
            message = "Receiving book…"
            job = scope.launch {
                try {
                    val book = withContext(Dispatchers.IO) {
                        DataInputStream(BufferedInputStream(input)).use { data ->
                            val frame = TransferFrame.readHeader(data)
                            // Staging and final storage use the same filesystem: no extra copy.
                            require(TransferFrame.fits(frame.length, context.filesDir.usableSpace)) { "Not enough phone storage for this book." }
                            withContext(Dispatchers.Main) { if (current(epoch, endpoint)) total = frame.length }
                            val temp = File.createTempFile("incoming-", ".part", context.filesDir)
                            try {
                                temp.outputStream().use { frame.receive(data, it) }
                                withContext(Dispatchers.Main) {
                                    if (current(epoch, endpoint)) {
                                        waitingForReceipt = true
                                        message = "Verifying received file and redistribution rights…"
                                        watch(epoch, endpoint, receiptMillis, "Verification timed out.")
                                    }
                                }
                                val fields = frame.key.split(':')
                                s.data.backend.receive(BookReference(fields[0], fields[1]), fields[2], temp)
                            } finally { temp.delete() }
                        }
                    }
                    if (!current(epoch, endpoint)) return@launch
                    s.register(listOf(book))
                    reply(endpoint, "saved:$id:${book.key}")
                    finish("Saved ${book.title} to My Library.")
                    // The durable database write already succeeded; a refresh failure must not
                    // turn a successful transfer into a rejected receipt.
                    try { s.data.refresh() } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { /* Periodic library refresh will retry. */ }
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    if (current(epoch, endpoint)) {
                        reply(endpoint, "declined:$id")
                        finish(e.message ?: "Transfer failed.", cancel = true)
                    }
                }
            }
        }
        override fun onPayloadTransferUpdate(endpoint: String, update: PayloadTransferUpdate) {
            if (closed || cycle != connectionGeneration || endpoint != peer || !connected || update.payloadId != transferId || !busy) return
            val epoch = generation
            when (update.status) {
                PayloadTransferUpdate.Status.FAILURE, PayloadTransferUpdate.Status.CANCELED -> {
                    resetConnection("Transfer stopped. Reconnecting…", restart = true)
                }
                PayloadTransferUpdate.Status.IN_PROGRESS -> if (!waitingForReceipt && update.bytesTransferred > lastProgress) {
                    lastProgress = update.bytesTransferred
                    transferred = update.bytesTransferred
                    message = if (isList) "Sending reading list…" else "${update.bytesTransferred / 1024} KB transferred"
                    watch(epoch, endpoint, idleMillis, "Transfer stalled. Reconnecting…")
                }
                PayloadTransferUpdate.Status.SUCCESS -> {
                    if (!waitingForReceipt) {
                        waitingForReceipt = true
                        message = if (receiving) "Checking received file…" else "Waiting for receiver confirmation…"
                        watch(epoch, endpoint, receiptMillis, "No confirmation. Reconnect and try again.")
                    }
                }
            }
        }
    }
    private fun lifecycle(cycle: Long) = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(id: String, info: ConnectionInfo) {
            if (closed || cycle != connectionGeneration) return
            if (peer.isNotEmpty() && peer != id) { api.rejectConnection(id); return }
            peer = id
            confirmation = "Compare code ${info.authenticationDigits} with ${info.endpointName}."
            message = ""
            connectionTimer?.cancel()
            connectionTimer = scope.launch {
                delay(45_000L)
                if (!connected && peer == id) resetConnection("Connection confirmation timed out.", true)
            }
        }
        override fun onConnectionResult(id: String, resolution: ConnectionResolution) {
            if (closed || cycle != connectionGeneration || id != peer) return
            connectionTimer?.cancel(); connectionTimer = null; confirmation = ""
            if (!resolution.status.isSuccess) { resetConnection("Connection declined or unavailable.", true); return }
            connected = true; api.stopAdvertising(); api.stopDiscovery(); devices.clear()
            message = "Connected. Keep both phones on this screen."
        }
        override fun onDisconnected(id: String) {
            if (!closed && cycle == connectionGeneration && id == peer) resetConnection("Phone disconnected.", true)
        }
    }
    fun connect(id: String) {
        if (closed || peer.isNotEmpty()) return
        peer = id; message = "Connecting…"
        connectionTimer?.cancel()
        connectionTimer = scope.launch {
            delay(45_000L)
            if (!connected && peer == id) resetConnection("Connection timed out.", true)
        }
        val cycle = connectionGeneration
        api.requestConnection(Build.MODEL, id, lifecycle(cycle)).addOnFailureListener {
            if (cycle == connectionGeneration && !connected && peer == id) resetConnection("Could not connect to this phone.", true)
        }
    }
    fun accept() {
        val id = peer
        if (id.isEmpty() || confirmation.isEmpty()) return
        confirmation = ""
        val cycle = connectionGeneration
        api.acceptConnection(id, payloads(cycle)).addOnFailureListener {
            if (cycle == connectionGeneration && peer == id && !connected) resetConnection("Connection failed.", true)
        }
    }
    fun decline() {
        val id = peer
        if (id.isNotEmpty()) api.rejectConnection(id)
        resetConnection("Connection declined.", true)
    }
    fun start(asReceiver: Boolean) {
        if (closed || peer.isNotEmpty()) return
        started = true
        api.stopAdvertising(); api.stopDiscovery(); devices.clear()
        receiving = asReceiver
        message = if (asReceiver) "Waiting for a nearby sender…" else "Looking for a receiving phone…"
        val strategy = Strategy.P2P_POINT_TO_POINT
        val cycle = ++connectionGeneration
        val task = if (asReceiver) api.startAdvertising(Build.MODEL, service, lifecycle(cycle),
            AdvertisingOptions.Builder().setStrategy(strategy).build())
        else api.startDiscovery(service, object : EndpointDiscoveryCallback() {
            override fun onEndpointFound(id: String, info: DiscoveredEndpointInfo) { if (!closed && cycle == connectionGeneration && !receiving && !connected) devices[id] = info.endpointName }
            override fun onEndpointLost(id: String) { if (cycle == connectionGeneration) devices.remove(id) }
        }, DiscoveryOptions.Builder().setStrategy(strategy).build())
        task.addOnFailureListener { if (!closed && cycle == connectionGeneration && !connected) message = it.localizedMessage ?: "Enable Bluetooth and Wi-Fi, then retry." }
    }
    fun send(book: BookOffer, record: DownloadRecord) {
        if (busy || receiving || !connected || !book.canShare) return
        val file = File(record.path)
        if (!file.isFile || file.length() <= 0) { message = "Downloaded file is missing."; return }
        val target = peer
        val epoch = begin(target)
        total = file.length(); message = "Verifying original file and redistribution rights…"
        watch(epoch, target, receiptMillis, "Source verification timed out.")
        job = scope.launch {
            var pending: InputStream? = null
            try {
                val verified = withContext(Dispatchers.IO) { s.data.backend.verifySend(book, record) }
                withContext(Dispatchers.IO) { pending = TransferFrame.open(verified.key, file) }
                val input = checkNotNull(pending)
                if (!current(epoch, target)) return@launch
                stream = input
                pending = null
                val payload = Payload.fromStream(input)
                transferId = payload.id; receipt = verified.key
                message = "Sending ${book.title}…"
                watch(epoch, target, idleMillis, "Transfer stalled. Reconnecting…")
                api.sendPayload(target, payload).addOnFailureListener {
                    if (current(epoch, target)) finish("Could not send the file. Try again.", cancel = true)
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (current(epoch, target)) finish(e.message ?: "Rights or file could not be verified.", cancel = true)
            } finally { runCatching { pending?.close() } }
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
            session.connect(id)
        } }
    }
    if (session.confirmation.isNotEmpty()) {
        Note("Confirm the other phone",session.confirmation)
        Btn("Codes match · Accept") {
            session.accept()
        }
        Btn("Decline") { session.decline() }
    }
    if (session.connected && !session.receiving && !session.busy) {
        val collection = s.activeCollection
        val selection = collection?.books ?: s.downloadedBooks
        if (collection != null && selection.isNotEmpty()) {
            Foot("Send all ${selection.size} books as a reading list, just like Share Link. The receiver downloads available files from their original sources.")
            Btn("Send entire collection") { session.sendList(collection.name, selection.toList()) }
        }
        if (selection.isNotEmpty()) {
            Foot("Share any book reference. Direct file transfer is available only for verified redistributable books.")
            selection.distinctBy(s::collectionKey).forEach { book ->
                Btn("Share ${book.title} as reading list") { session.sendList(book.title.take(80), listOf(book)) }
            }
        }
        val eligible = selection.map { item ->
            val listed = s.offer(item)
            // Prefer the downloaded edition/format, not a stale collection placeholder.
            s.downloadedBooks.firstOrNull { s.sameEdition(item, it) && s.offer(it).canShare }?.let(s::offer) ?: listed
        }.distinctBy { it.key }.mapNotNull { b ->
            s.data.records.find { it.key == b.key && it.status == "ready" && b.canShare }?.let { b to it }
        }
        if (eligible.isEmpty()) Foot("No downloaded files are verified for direct redistribution. You can still share a reading list.")
        eligible.forEach { (book, record) ->
            Foot("${book.author} · ${book.rights} · ${book.url} · Original file only; non-commercial sharing.")
            Btn("Send ${book.title}") { session.send(book,record) }
        }
    }
    session.receivedList?.let { preview ->
        Note("Received reading list", "${preview.name} · ${preview.books.size} books")
        Btn("Open received collection", enabled = !session.busy) { session.openReceivedList() }
    }
    if (session.busy) {
        if (session.total > 0) Progress((session.transferred.toFloat() / session.total).coerceIn(0f,1f))
        else androidx.compose.material3.LinearProgressIndicator()
        Btn("Cancel transfer") { session.cancelTransfer() }
    }
    if (session.message.isNotBlank()) Foot(session.message)
    }
}
