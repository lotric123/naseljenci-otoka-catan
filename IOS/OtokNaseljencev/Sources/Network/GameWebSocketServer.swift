import CryptoKit
import Foundation
import Network

final class GameWebSocketServer {
    let port: UInt16
    var onCommand: ((String, ClientCommand) -> Void)?
    var onClientConnected: ((String) -> Void)?
    var onClientDisconnected: ((String, String?) -> Void)?
    var initialPublicStateProvider: (() -> PublicGameState)?

    private let queue = DispatchQueue(label: "si.otoknaseljencev.wsserver")
    private var listener: NWListener?
    private var connections: [String: ClientConnection] = [:]
    private var playerIdByConnection: [String: String] = [:]
    private var lastPublicJson: String?

    init(port: UInt16 = 8080) {
        self.port = port
    }

    func start() {
        queue.async { [weak self] in
            guard let self else { return }
            self.stopInternal()
            do {
                let params = NWParameters.tcp
                params.allowLocalEndpointReuse = true
                guard let nwPort = NWEndpoint.Port(rawValue: self.port) else { return }
                let listener = try NWListener(using: params, on: nwPort)
                listener.service = NWListener.Service(
                    name: "OtokNaseljencev",
                    type: "_catanboard._tcp"
                )
                listener.newConnectionHandler = { [weak self] nwConn in
                    self?.acceptConnection(nwConn)
                }
                listener.stateUpdateHandler = { state in
                    if case let .failed(error) = state {
                        print("WebSocket server listener failed: \(error)")
                    }
                }
                listener.start(queue: self.queue)
                self.listener = listener
            } catch {
                print("Unable to start server on port \(self.port): \(error)")
            }
        }
    }

    func stop() {
        queue.async { [weak self] in
            self?.stopInternal()
        }
    }

    private func stopInternal() {
        listener?.cancel()
        listener = nil
        for (_, conn) in connections {
            conn.nwConnection.cancel()
        }
        connections.removeAll()
        playerIdByConnection.removeAll()
    }

    func bindPlayerToSession(connectionId: String, playerId: String) {
        queue.async { [weak self] in
            self?.playerIdByConnection[connectionId] = playerId
        }
    }

    func sendToSession(connectionId: String, message: ServerMessage) {
        queue.async { [weak self] in
            guard let self,
                  let conn = self.connections[connectionId],
                  conn.isWebSocket,
                  let data = try? WireJson.encoder.encode(message),
                  let text = String(data: data, encoding: .utf8) else { return }
            self.sendWebSocketText(text, on: conn.nwConnection)
        }
    }

    func broadcastState(_ gameState: GameState) {
        let publicMsg = ServerMessage.publicBoardUpdate(state: StateProjector.toPublic(gameState))
        guard let publicData = try? WireJson.encoder.encode(publicMsg),
              let publicText = String(data: publicData, encoding: .utf8) else { return }

        var privateTexts: [String: String] = [:]
        for player in gameState.players where !player.isBot {
            if let priv = StateProjector.toPrivate(gameState, playerId: player.id),
               let pData = try? WireJson.encoder.encode(ServerMessage.privateHandUpdate(state: priv)),
               let pText = String(data: pData, encoding: .utf8) {
                privateTexts[player.id] = pText
            }
        }

        queue.async { [weak self] in
            guard let self else { return }
            self.lastPublicJson = publicText
            for (connId, conn) in self.connections where conn.isWebSocket {
                self.sendWebSocketText(publicText, on: conn.nwConnection)
                if let playerId = self.playerIdByConnection[connId],
                   let pText = privateTexts[playerId] {
                    self.sendWebSocketText(pText, on: conn.nwConnection)
                }
            }
        }
    }

    // MARK: - Connection Lifecycle

    private func acceptConnection(_ nwConnection: NWConnection) {
        let connId = UUID().uuidString.prefix(12).lowercased()
        let session = ClientConnection(id: connId, nwConnection: nwConnection)
        connections[connId] = session

        nwConnection.stateUpdateHandler = { [weak self] state in
            guard let self else { return }
            switch state {
            case .failed, .cancelled:
                self.handleClosedConnection(connId)
            default:
                break
            }
        }
        nwConnection.start(queue: queue)
        receiveLoop(connId: connId)
    }

    private func handleClosedConnection(_ connId: String) {
        guard let removed = connections.removeValue(forKey: connId) else { return }
        let playerId = playerIdByConnection.removeValue(forKey: connId)
        if removed.isWebSocket {
            DispatchQueue.main.async { [weak self] in
                self?.onClientDisconnected?(connId, playerId)
            }
        }
    }

    private func receiveLoop(connId: String) {
        guard let session = connections[connId] else { return }
        session.nwConnection.receive(minimumIncompleteLength: 1, maximumLength: 65536) { [weak self] data, _, isComplete, error in
            guard let self else { return }
            if let data, !data.isEmpty {
                self.processIncomingData(data, connId: connId)
            }
            if isComplete || error != nil {
                session.nwConnection.cancel()
                self.handleClosedConnection(connId)
                return
            }
            self.receiveLoop(connId: connId)
        }
    }

    private func processIncomingData(_ data: Data, connId: String) {
        guard let session = connections[connId] else { return }
        session.buffer.append(data)

        if !session.isWebSocket {
            handleHttpBuffer(session: session)
        } else {
            parseWebSocketFrames(session: session)
        }
    }

    // MARK: - HTTP Routing & WebSocket Upgrade

    private func handleHttpBuffer(session: ClientConnection) {
        let separator = Data("\r\n\r\n".utf8)
        guard let range = session.buffer.range(of: separator) else { return }
        let headerData = session.buffer.subdata(in: 0..<range.lowerBound)
        session.buffer.removeSubrange(0..<range.upperBound)

        guard let headerString = String(data: headerData, encoding: .utf8) else {
            session.nwConnection.cancel()
            return
        }

        let lines = headerString.components(separatedBy: "\r\n")
        guard let requestLine = lines.first else {
            session.nwConnection.cancel()
            return
        }
        let parts = requestLine.split(separator: " ")
        guard parts.count >= 2 else {
            session.nwConnection.cancel()
            return
        }

        let method = String(parts[0]).uppercased()
        let rawTarget = String(parts[1])
        let path = rawTarget.split(separator: "?", maxSplits: 1).first.map(String.init) ?? rawTarget

        var headers: [String: String] = [:]
        for line in lines.dropFirst() {
            if let colonIdx = line.firstIndex(of: ":") {
                let key = line[..<colonIdx].trimmingCharacters(in: .whitespaces).lowercased()
                let val = line[line.index(after: colonIdx)...].trimmingCharacters(in: .whitespaces)
                headers[key] = val
            }
        }

        if path == "/ws",
           headers["upgrade"]?.lowercased() == "websocket",
           let wsKey = headers["sec-websocket-key"] {
            let magic = wsKey + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
            let digest = Insecure.SHA1.hash(data: Data(magic.utf8))
            let acceptKey = Data(digest).base64EncodedString()

            let response =
                "HTTP/1.1 101 Switching Protocols\r\n" +
                "Upgrade: websocket\r\n" +
                "Connection: Upgrade\r\n" +
                "Sec-WebSocket-Accept: \(acceptKey)\r\n\r\n"

            session.isWebSocket = true
            session.nwConnection.send(content: Data(response.utf8), completion: .contentProcessed { [weak self] err in
                guard let self, err == nil else { return }
                DispatchQueue.main.async {
                    self.onClientConnected?(session.id)
                }
                if let cached = self.lastPublicJson {
                    self.sendWebSocketText(cached, on: session.nwConnection)
                } else if let snapshot = self.initialPublicStateProvider?(),
                          let data = try? WireJson.encoder.encode(ServerMessage.publicBoardUpdate(state: snapshot)),
                          let text = String(data: data, encoding: .utf8) {
                    self.sendWebSocketText(text, on: session.nwConnection)
                }
            })
            if !session.buffer.isEmpty {
                parseWebSocketFrames(session: session)
            }
            return
        }

        guard method == "GET" else {
            sendHttpResponse(status: "405 Method Not Allowed", contentType: "text/plain", body: Data("Method Not Allowed".utf8), on: session.nwConnection)
            return
        }

        switch path {
        case "/", "/index.html":
            serveAsset("web/index.html", contentType: "text/html; charset=utf-8", on: session.nwConnection)
        case "/styles.css":
            serveAsset("web/styles.css", contentType: "text/css; charset=utf-8", on: session.nwConnection)
        case "/app.js":
            serveAsset("web/app.js", contentType: "application/javascript; charset=utf-8", on: session.nwConnection)
        case "/manifest.webmanifest":
            serveAsset("web/manifest.webmanifest", contentType: "application/manifest+json; charset=utf-8", on: session.nwConnection)
        case "/favicon.svg":
            serveAsset("web/favicon.svg", contentType: "image/svg+xml", on: session.nwConnection)
        case "/health":
            sendHttpResponse(status: "200 OK", contentType: "application/json", body: Data("{\"status\":\"ok\"}".utf8), on: session.nwConnection)
        default:
            sendHttpResponse(status: "404 Not Found", contentType: "text/plain", body: Data("Not Found".utf8), on: session.nwConnection)
        }
    }

    private func serveAsset(_ relativePath: String, contentType: String, on conn: NWConnection) {
        if let resURL = Bundle.main.resourceURL?.appendingPathComponent(relativePath),
           let data = try? Data(contentsOf: resURL) {
            sendHttpResponse(status: "200 OK", contentType: contentType, body: data, on: conn)
        } else {
            sendHttpResponse(status: "404 Not Found", contentType: "text/plain", body: Data("Asset Not Found".utf8), on: conn)
        }
    }

    private func sendHttpResponse(status: String, contentType: String, body: Data, on conn: NWConnection) {
        let header =
            "HTTP/1.1 \(status)\r\n" +
            "Content-Type: \(contentType)\r\n" +
            "Content-Length: \(body.count)\r\n" +
            "Cache-Control: no-cache\r\n" +
            "Connection: close\r\n\r\n"
        var full = Data(header.utf8)
        full.append(body)
        conn.send(content: full, completion: .contentProcessed { _ in
            conn.cancel()
        })
    }

    // MARK: - RFC 6455 Framing

    private func parseWebSocketFrames(session: ClientConnection) {
        while true {
            let bytes = session.buffer
            guard bytes.count >= 2 else { return }

            let b0 = bytes[bytes.startIndex]
            let b1 = bytes[bytes.startIndex + 1]
            let fin = (b0 & 0x80) != 0
            let opcode = b0 & 0x0F
            let masked = (b1 & 0x80) != 0
            var length = UInt64(b1 & 0x7F)
            var offset = 2

            if length == 126 {
                guard bytes.count >= offset + 2 else { return }
                length = UInt64(bytes[bytes.startIndex + offset]) << 8 | UInt64(bytes[bytes.startIndex + offset + 1])
                offset += 2
            } else if length == 127 {
                guard bytes.count >= offset + 8 else { return }
                var val: UInt64 = 0
                for i in 0..<8 {
                    val = (val << 8) | UInt64(bytes[bytes.startIndex + offset + i])
                }
                length = val
                offset += 8
            }

            if length > 1_048_576 {
                session.nwConnection.cancel()
                return
            }

            var maskKey: [UInt8] = []
            if masked {
                guard bytes.count >= offset + 4 else { return }
                maskKey = [
                    bytes[bytes.startIndex + offset],
                    bytes[bytes.startIndex + offset + 1],
                    bytes[bytes.startIndex + offset + 2],
                    bytes[bytes.startIndex + offset + 3]
                ]
                offset += 4
            }

            let intLength = Int(length)
            guard bytes.count >= offset + intLength else { return }

            var payload = Data(capacity: intLength)
            if intLength > 0 {
                let sliceStart = bytes.startIndex + offset
                for i in 0..<intLength {
                    let raw = bytes[sliceStart + i]
                    let decoded = masked ? (raw ^ maskKey[i % 4]) : raw
                    payload.append(decoded)
                }
            }
            session.buffer.removeFirst(offset + intLength)

            switch opcode {
            case 0x8: // Close
                sendWebSocketControlFrame(opcode: 0x8, payload: Data(), on: session.nwConnection)
                session.nwConnection.cancel()
                handleClosedConnection(session.id)
                return

            case 0x9: // Ping
                sendWebSocketControlFrame(opcode: 0xA, payload: payload, on: session.nwConnection)

            case 0xA: // Pong
                break

            case 0x1: // Text frame
                if fin {
                    deliverWebSocketText(payload, connId: session.id)
                } else {
                    session.fragmentedMessage.append(payload)
                }

            case 0x0: // Continuation frame
                session.fragmentedMessage.append(payload)
                if fin {
                    let complete = session.fragmentedMessage
                    session.fragmentedMessage.removeAll(keepingCapacity: false)
                    deliverWebSocketText(complete, connId: session.id)
                }

            default:
                break
            }
        }
    }

    private func deliverWebSocketText(_ data: Data, connId: String) {
        do {
            let cmd = try WireJson.decoder.decode(ClientCommand.self, from: data)
            DispatchQueue.main.async { [weak self] in
                self?.onCommand?(connId, cmd)
            }
        } catch {
            sendToSession(
                connectionId: connId,
                message: .actionError(message: "Neveljaven ukaz: \(error.localizedDescription)")
            )
        }
    }

    private func sendWebSocketText(_ text: String, on conn: NWConnection) {
        let frame = buildWebSocketFrame(opcode: 0x1, payload: Data(text.utf8))
        conn.send(content: frame, completion: .contentProcessed { _ in })
    }

    private func sendWebSocketControlFrame(opcode: UInt8, payload: Data, on conn: NWConnection) {
        let frame = buildWebSocketFrame(opcode: opcode, payload: payload)
        conn.send(content: frame, completion: .contentProcessed { _ in })
    }

    private func buildWebSocketFrame(opcode: UInt8, payload: Data) -> Data {
        var frame = Data()
        frame.append(0x80 | (opcode & 0x0F))
        let count = payload.count
        if count <= 125 {
            frame.append(UInt8(count))
        } else if count <= 65535 {
            frame.append(126)
            frame.append(UInt8((count >> 8) & 0xFF))
            frame.append(UInt8(count & 0xFF))
        } else {
            frame.append(127)
            let len64 = UInt64(count)
            for shift in stride(from: 56, through: 0, by: -8) {
                frame.append(UInt8((len64 >> shift) & 0xFF))
            }
        }
        frame.append(payload)
        return frame
    }
}

private final class ClientConnection {
    let id: String
    let nwConnection: NWConnection
    var buffer = Data()
    var fragmentedMessage = Data()
    var isWebSocket = false

    init(id: String, nwConnection: NWConnection) {
        self.id = id
        self.nwConnection = nwConnection
    }
}
