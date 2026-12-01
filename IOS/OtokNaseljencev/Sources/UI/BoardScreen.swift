import SwiftUI

struct BoardScreen: View {
    @ObservedObject var viewModel: TabletViewModel

    @State private var viewRotationDeg: Double = 0.0
    @State private var perspectiveTilt: Double = 0.28
    @State private var confirmReturnLobby = false

    private var state: GameState { viewModel.state }

    private var safeInsets: BoardSafeInsets {
        BoardSafeInsets(
            top: state.players.contains { $0.seat == .ZGORAJ } ? 94 : 26,
            bottom: state.players.contains { $0.seat == .SPODAJ } ? 94 : 26,
            left: state.players.contains { $0.seat == .LEVO } ? 96 : 26,
            right: state.players.contains { $0.seat == .DESNO } ? 96 : 26
        )
    }

    var body: some View {
        ZStack {
            AppTheme.deepOcean.ignoresSafeArea()

            // Full-screen isometric animated Catan board
            HexBoardCanvas(
                state: state,
                interactivePlayerId: viewModel.interactiveLocalPlayerId,
                viewRotationDeg: viewRotationDeg,
                perspectiveTilt: perspectiveTilt,
                safeInsets: safeInsets,
                onVertexTap: { viewModel.onVertexTapped($0) },
                onEdgeTap: { viewModel.onEdgeTapped($0) },
                onTileTap: { viewModel.onTileTapped($0) }
            )
            .ignoresSafeArea()

            // Floating player seat cards along 4 screen edges
            floatingPlayerSeats

            // Top-left status & action log terminal
            VStack(alignment: .leading, spacing: 8) {
                statusHeaderPill
                ActionHistoryTerminal(entries: state.log)
            }
            .frame(maxWidth: 270, alignment: .leading)
            .position(x: 150, y: 120)

            // Top-right 2-row host toolbar
            VStack(alignment: .trailing, spacing: 8) {
                hostToolbar
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
            .padding(.top, 14)
            .padding(.trailing, 16)

            // Active discard notification banner
            if state.phase == .CAKANJE_NA_ODLAGANJE {
                discardBanner
                    .frame(maxHeight: .infinity, alignment: .bottom)
                    .padding(.bottom, 108)
            }

            // Dice Roll Overlay
            if viewModel.showDiceOverlay, let roll = state.lastDiceRoll {
                AnimatedDiceOverlay(roll: roll, rollerName: state.activePlayer?.name ?? "")
            }

            // Error toast banner
            if let err = viewModel.activeErrorBanner {
                Text(err)
                    .font(.subheadline.bold())
                    .foregroundColor(.white)
                    .padding(.horizontal, 18)
                    .padding(.vertical, 10)
                    .background(AppTheme.dangerRed)
                    .clipShape(Capsule())
                    .shadow(radius: 8)
                    .frame(maxHeight: .infinity, alignment: .top)
                    .padding(.top, 70)
            }

            // Victory Overlay
            if state.phase == .KONEC_IGRE,
               let winnerId = state.winnerPlayerId,
               let winner = state.player(byId: winnerId) {
                VictoryOverlay(
                    winner: winner,
                    players: state.players,
                    onNewGame: { viewModel.returnToLobby() }
                )
            }
        }
        .onAppear { syncViewOrientation(animated: false) }
        .onChange(of: state.activePlayerIndex) { _ in syncViewOrientation(animated: true) }
        .onChange(of: viewModel.rotationMode) { _ in syncViewOrientation(animated: true) }
        .sheet(isPresented: $viewModel.showLocalControlSheet) {
            LocalPlayerControlSheet(viewModel: viewModel)
        }
        .sheet(isPresented: $viewModel.showRulesSheet) {
            RulesSheet()
        }
        .popover(isPresented: $viewModel.showQRPopover) {
            qrPopoverContent
        }
        .confirmationDialog(
            "Izberi igralca za krajo surovine",
            isPresented: Binding(
                get: { viewModel.pendingRobberTileId != nil },
                set: { if !$0 { viewModel.pendingRobberTileId = nil } }
            ),
            titleVisibility: .visible
        ) {
            if let tileId = viewModel.pendingRobberTileId,
               let thiefId = viewModel.interactiveLocalPlayerId {
                let victims = GameEngine.shared.eligibleRobberVictims(state, tileId: tileId, thiefId: thiefId)
                ForEach(victims) { victim in
                    Button("\(victim.name) (\(victim.totalResourceCount) kart)") {
                        viewModel.confirmRobberVictim(victim.id)
                    }
                }
                Button("Prekliči", role: .cancel) {
                    viewModel.pendingRobberTileId = nil
                }
            }
        }
        .alert("Nazaj v avlo?", isPresented: $confirmReturnLobby) {
            Button("Da, v avlo", role: .destructive) {
                viewModel.returnToLobby()
            }
            Button("Prekliči", role: .cancel) {}
        } message: {
            Text("Trenutna igra bo prekinjena, shramba pa izbrisana.")
        }
    }

    private func syncViewOrientation(animated: Bool) {
        let targetRot = BoardProjection.targetViewFacing(
            mode: viewModel.rotationMode,
            activeSeat: state.activePlayer?.seat
        )
        let targetTilt = BoardProjection.targetPerspectiveTilt(
            mode: viewModel.rotationMode,
            activeSeat: state.activePlayer?.seat
        )
        let delta = BoardProjection.shortestRotationDelta(from: viewRotationDeg, to: targetRot)
        let nextRot = viewRotationDeg + delta

        if animated {
            withAnimation(.easeInOut(duration: 0.72)) {
                viewRotationDeg = nextRot
                perspectiveTilt = targetTilt
            }
        } else {
            viewRotationDeg = nextRot
            perspectiveTilt = targetTilt
        }
    }

    // MARK: - Subviews

    private var floatingPlayerSeats: some View {
        ZStack {
            if let topP = state.players.first(where: { $0.seat == .ZGORAJ }) {
                seatButton(topP)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
                    .padding(.top, 10)
            }
            if let bottomP = state.players.first(where: { $0.seat == .SPODAJ }) {
                seatButton(bottomP)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
                    .padding(.bottom, 10)
            }
            if let leftP = state.players.first(where: { $0.seat == .LEVO }) {
                seatButton(leftP)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
                    .padding(.leading, 8)
            }
            if let rightP = state.players.first(where: { $0.seat == .DESNO }) {
                seatButton(rightP)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .trailing)
                    .padding(.trailing, 8)
            }
        }
    }

    private func seatButton(_ player: PlayerState) -> some View {
        let isActive = state.activePlayer?.id == player.id
        return Button {
            if !player.isBot {
                viewModel.openLocalControls(for: player.id)
            }
        } label: {
            RotatedPlayerCard(
                player: player,
                isActive: isActive,
                mustDiscard: state.pendingDiscardPlayerIds.contains(player.id)
            )
        }
        .buttonStyle(.plain)
    }

    private var statusHeaderPill: some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(phaseHeadline)
                .font(.caption.bold())
                .foregroundColor(AppTheme.goldAccent)
            if let active = state.activePlayer {
                HStack(spacing: 6) {
                    Circle().fill(active.color.swiftUIColor).frame(width: 10, height: 10)
                    Text("Na vrsti: \(active.name)")
                        .font(.caption2.bold())
                        .foregroundColor(.white)
                    if let roll = state.lastDiceRoll {
                        Text("🎲 \(roll.sum)")
                            .font(.caption2.bold())
                            .foregroundColor(AppTheme.goldAccent)
                    }
                }
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .background(AppTheme.panelNavy)
        .overlay(RoundedRectangle(cornerRadius: 12).stroke(Color.white.opacity(0.15), lineWidth: 1))
        .clipShape(RoundedRectangle(cornerRadius: 12))
    }

    private var phaseHeadline: String {
        switch state.phase {
        case .LOBBY: return "Avla"
        case .ZACETNA_POSTAVITEV_NASELJA: return "Postavi začetno naselje"
        case .ZACETNA_POSTAVITEV_CESTE: return "Postavi začetno cesto"
        case .MET_KOCK: return "Poteza \(state.turnNumber) • Met kock"
        case .CAKANJE_NA_ODLAGANJE: return "Sedmica! Odlaganje kart"
        case .PREMIK_ROPARJA: return "Tapni polje za roparja"
        case .GLAVNA_FAZA: return "Poteza \(state.turnNumber) • Gradnja & menjava"
        case .GRADNJA_CEST_KARTA: return "Gradnja cest (\(state.pendingRoadBuildingRemaining) preost.)"
        case .KONEC_IGRE: return "Konec igre"
        }
    }

    private var hostToolbar: some View {
        VStack(alignment: .trailing, spacing: 6) {
            HStack(spacing: 6) {
                Button {
                    viewModel.openLocalControls()
                } label: {
                    Label("Igraj na tablici", systemImage: "gamecontroller.fill")
                }
                .buttonStyle(HostActionButtonStyle(tint: Color(hex: 0xFF0284C7)))
                .disabled(state.players.allSatisfy { $0.isBot })

                Button {
                    viewModel.undoLastMove()
                } label: {
                    Label("Razveljavi", systemImage: "arrow.uturn.backward")
                }
                .buttonStyle(HostActionButtonStyle(tint: Color(hex: 0xFF334155)))
                .disabled(!viewModel.canUndo)

                Button {
                    confirmReturnLobby = true
                } label: {
                    Label("Avla", systemImage: "rectangle.portrait.and.arrow.right")
                }
                .buttonStyle(HostActionButtonStyle(tint: Color(hex: 0xFF475569)))
            }

            HStack(spacing: 6) {
                Button {
                    viewModel.toggleRotationMode()
                } label: {
                    Label(viewModel.rotationMode.labelSl, systemImage: "arrow.triangle.2.circlepath")
                }
                .buttonStyle(HostActionButtonStyle(tint: Color(hex: 0xFF1E3A5F)))

                Button {
                    viewModel.sfxMuted.toggle()
                } label: {
                    Image(systemName: viewModel.sfxMuted ? "speaker.slash.fill" : "speaker.wave.2.fill")
                }
                .buttonStyle(HostActionButtonStyle(tint: Color(hex: 0xFF1E3A5F)))

                Button {
                    viewModel.musicMuted.toggle()
                } label: {
                    Image(systemName: viewModel.musicMuted ? "music.note.slash" : "music.note")
                }
                .buttonStyle(HostActionButtonStyle(tint: Color(hex: 0xFF1E3A5F)))

                Button {
                    viewModel.showQRPopover = true
                } label: {
                    Image(systemName: "qrcode")
                }
                .buttonStyle(HostActionButtonStyle(tint: Color(hex: 0xFF1E3A5F)))

                Button {
                    viewModel.showRulesSheet = true
                } label: {
                    Label("Navodila", systemImage: "book.fill")
                }
                .buttonStyle(HostActionButtonStyle(tint: Color(hex: 0xFF1E3A5F)))
            }
        }
    }

    private var discardBanner: some View {
        let waitingNames = state.players
            .filter { state.pendingDiscardPlayerIds.contains($0.id) }
            .map { $0.name }
            .joined(separator: ", ")
        return HStack(spacing: 10) {
            Image(systemName: "exclamationmark.triangle.fill")
                .foregroundColor(.yellow)
            Text("Čakanje na odlaganje kart: \(waitingNames)")
                .font(.caption.bold())
                .foregroundColor(.white)
            if state.players.contains(where: { !$0.isBot && state.pendingDiscardPlayerIds.contains($0.id) }) {
                Button("Odvrzi") {
                    viewModel.openLocalControls()
                }
                .buttonStyle(.borderedProminent)
                .tint(.orange)
                .controlSize(.small)
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 8)
        .background(AppTheme.panelNavy)
        .clipShape(Capsule())
    }

    private var qrPopoverContent: some View {
        VStack(spacing: 12) {
            Text("Povezava telefonov")
                .font(.headline)
            if let qr = viewModel.qrImage {
                Image(uiImage: qr)
                    .interpolation(.none)
                    .resizable()
                    .scaledToFit()
                    .frame(width: 180, height: 180)
            }
            Text(viewModel.serverURL)
                .font(.system(.caption, design: .monospaced))
        }
        .padding(20)
    }
}

private struct RotatedPlayerCard: View {
    let player: PlayerState
    let isActive: Bool
    let mustDiscard: Bool

    @State private var pulseHighlight = false

    private var isSideSeat: Bool {
        player.seat == .LEVO || player.seat == .DESNO
    }

    var body: some View {
        let cardContent = HStack(spacing: 8) {
            Circle()
                .fill(player.color.swiftUIColor)
                .frame(width: 16, height: 16)
                .overlay(Circle().stroke(Color.white, lineWidth: 1.5))

            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 4) {
                    Text(player.name)
                        .font(.caption.bold())
                        .foregroundColor(.white)
                        .lineLimit(1)
                    if player.isBot {
                        Text("BOT")
                            .font(.system(size: 9, weight: .heavy))
                            .padding(.horizontal, 4)
                            .padding(.vertical, 1)
                            .background(Color.white.opacity(0.18))
                            .foregroundColor(AppTheme.goldAccent)
                            .clipShape(Capsule())
                    }
                    if mustDiscard {
                        Text("ODLOŽI")
                            .font(.system(size: 9, weight: .heavy))
                            .padding(.horizontal, 4)
                            .padding(.vertical, 1)
                            .background(AppTheme.dangerRed)
                            .foregroundColor(.white)
                            .clipShape(Capsule())
                    }
                }

                HStack(spacing: 8) {
                    Text("🏆 \(player.publicVictoryPoints)")
                    Text("🃏 \(player.totalResourceCount)")
                    Text("📜 \(player.devCards.count)")
                    if player.playedKnights > 0 {
                        Text("⚔️ \(player.playedKnights)")
                    }
                    Text("🛣️ \(player.roadLength)")
                }
                .font(.system(size: 10, weight: .semibold))
                .foregroundColor(AppTheme.textMuted)
            }

            if player.hasLongestRoad || player.hasLargestArmy {
                VStack(spacing: 2) {
                    if player.hasLongestRoad {
                        Text("🛣️+2")
                            .font(.system(size: 9, weight: .bold))
                            .foregroundColor(AppTheme.goldAccent)
                    }
                    if player.hasLargestArmy {
                        Text("⚔️+2")
                            .font(.system(size: 9, weight: .bold))
                            .foregroundColor(AppTheme.goldAccent)
                    }
                }
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 7)
        .frame(width: 235, height: 60)
        .background(AppTheme.cardNavy)
        .overlay(
            RoundedRectangle(cornerRadius: 12)
                .stroke(
                    isActive
                        ? (pulseHighlight ? AppTheme.successGreen : AppTheme.activeYellow)
                        : Color.white.opacity(0.18),
                    lineWidth: isActive ? 3.0 : 1.0
                )
        )
        .clipShape(RoundedRectangle(cornerRadius: 12))
        .shadow(color: isActive ? AppTheme.activeYellow.opacity(0.35) : .clear, radius: 6)
        .onAppear { updatePulse() }
        .onChange(of: isActive) { _ in updatePulse() }

        return cardContent
            .rotationEffect(.degrees(player.seat.rotationDegrees))
            .frame(width: isSideSeat ? 66 : 235, height: isSideSeat ? 235 : 60)
    }

    private func updatePulse() {
        if isActive {
            withAnimation(.easeInOut(duration: 0.85).repeatForever(autoreverses: true)) {
                pulseHighlight = true
            }
        } else {
            pulseHighlight = false
        }
    }
}

private struct ActionHistoryTerminal: View {
    let entries: [String]

    var body: some View {
        VStack(alignment: .leading, spacing: 3) {
            ForEach(Array(entries.suffix(5).enumerated()), id: \.offset) { _, line in
                Text("• \(line)")
                    .font(.system(size: 10, weight: .medium))
                    .foregroundColor(AppTheme.textMuted)
                    .lineLimit(2)
            }
        }
        .padding(8)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.black.opacity(0.45))
        .clipShape(RoundedRectangle(cornerRadius: 10))
    }
}

private struct AnimatedDiceOverlay: View {
    let roll: DiceRoll
    let rollerName: String

    @State private var scale: CGFloat = 0.65

    var body: some View {
        VStack(spacing: 10) {
            Text("\(rollerName) je vrgel")
                .font(.subheadline.bold())
                .foregroundColor(AppTheme.textMuted)

            HStack(spacing: 16) {
                dieFace(roll.die1)
                dieFace(roll.die2)
            }

            Text("Vsota: \(roll.sum)")
                .font(.title2.weight(.heavy))
                .foregroundColor(roll.sum == 7 ? AppTheme.dangerRed : AppTheme.goldAccent)
        }
        .padding(24)
        .background(AppTheme.panelNavy)
        .overlay(RoundedRectangle(cornerRadius: 20).stroke(AppTheme.goldAccent, lineWidth: 2))
        .clipShape(RoundedRectangle(cornerRadius: 20))
        .shadow(radius: 16)
        .scaleEffect(scale)
        .onAppear {
            withAnimation(.spring(response: 0.35, dampingFraction: 0.6)) {
                scale = 1.0
            }
        }
    }

    private func dieFace(_ value: Int) -> some View {
        Text("\(value)")
            .font(.system(size: 32, weight: .black, design: .rounded))
            .foregroundColor(AppTheme.deepOcean)
            .frame(width: 60, height: 60)
            .background(Color(hex: 0xFFFDF3D7))
            .clipShape(RoundedRectangle(cornerRadius: 12))
            .shadow(radius: 4)
    }
}

private struct VictoryOverlay: View {
    let winner: PlayerState
    let players: [PlayerState]
    let onNewGame: () -> Void

    var body: some View {
        ZStack {
            Color.black.opacity(0.72).ignoresSafeArea()
            VStack(spacing: 16) {
                Text("🏆 ZMAGA! 🏆")
                    .font(.largeTitle.weight(.heavy))
                    .foregroundColor(AppTheme.goldAccent)

                Text("\(winner.name) je zmagal z \(winner.totalVictoryPoints) točkami!")
                    .font(.headline)
                    .foregroundColor(.white)

                VStack(spacing: 8) {
                    ForEach(players.sorted { $0.totalVictoryPoints > $1.totalVictoryPoints }) { p in
                        HStack {
                            Circle().fill(p.color.swiftUIColor).frame(width: 14, height: 14)
                            Text(p.name).foregroundColor(.white).fontWeight(.semibold)
                            Spacer()
                            Text("\(p.totalVictoryPoints) točk")
                                .foregroundColor(AppTheme.goldAccent)
                                .fontWeight(.bold)
                        }
                    }
                }
                .padding(14)
                .background(AppTheme.cardNavy)
                .clipShape(RoundedRectangle(cornerRadius: 12))

                Button("Nova igra (Avla)") {
                    onNewGame()
                }
                .buttonStyle(.borderedProminent)
                .tint(AppTheme.successGreen)
            }
            .padding(28)
            .frame(maxWidth: 420)
            .background(AppTheme.panelNavy)
            .overlay(RoundedRectangle(cornerRadius: 22).stroke(AppTheme.goldAccent, lineWidth: 2.5))
            .clipShape(RoundedRectangle(cornerRadius: 22))
        }
    }
}

private struct HostActionButtonStyle: ButtonStyle {
    let tint: Color

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.caption.bold())
            .foregroundColor(.white)
            .padding(.horizontal, 10)
            .padding(.vertical, 7)
            .background(tint.opacity(configuration.isPressed ? 0.65 : 0.92))
            .clipShape(Capsule())
    }
}
