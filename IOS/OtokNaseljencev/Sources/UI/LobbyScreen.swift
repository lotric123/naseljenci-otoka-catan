import SwiftUI

struct LobbyScreen: View {
    @ObservedObject var viewModel: TabletViewModel

    @State private var showAddHuman = false
    @State private var showAddBot = false
    @State private var newName = ""
    @State private var chosenSeat: SeatPosition = .SPODAJ
    @State private var chosenColor: PlayerColor = .RDECA
    @State private var chosenDifficulty: BotDifficulty = .SREDNJA

    var body: some View {
        ZStack {
            LinearGradient(
                colors: [AppTheme.deepOcean, AppTheme.oceanMid],
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            )
            .ignoresSafeArea()

            VStack(spacing: 16) {
                headerBar

                if viewModel.hasSavedGame {
                    resumeBanner
                }

                ScrollView {
                    HStack(alignment: .top, spacing: 20) {
                        playersSection
                            .frame(maxWidth: .infinity)

                        connectionSection
                            .frame(width: 310)
                    }
                    .padding(.horizontal, 24)
                    .padding(.bottom, 24)
                }
            }
            .padding(.top, 16)
        }
        .sheet(isPresented: $showAddHuman) {
            addPlayerSheet(isBot: false)
        }
        .sheet(isPresented: $showAddBot) {
            addPlayerSheet(isBot: true)
        }
        .sheet(isPresented: $viewModel.showRulesSheet) {
            RulesSheet()
        }
        .overlay(alignment: .top) {
            if let err = viewModel.activeErrorBanner {
                errorBanner(err)
            }
        }
    }

    private var headerBar: some View {
        HStack {
            VStack(alignment: .leading, spacing: 4) {
                Text("Otok Naseljencev")
                    .font(.system(size: 32, weight: .heavy, design: .rounded))
                    .foregroundColor(AppTheme.goldAccent)
                Text("Avla za pripravo mize • 2 do 4 igralci")
                    .font(.subheadline)
                    .foregroundColor(AppTheme.textMuted)
            }

            Spacer()

            HStack(spacing: 10) {
                Button {
                    viewModel.sfxMuted.toggle()
                } label: {
                    Label(viewModel.sfxMuted ? "SFX izkl." : "SFX", systemImage: viewModel.sfxMuted ? "speaker.slash.fill" : "speaker.wave.2.fill")
                }
                .buttonStyle(LobbyPillButtonStyle())

                Button {
                    viewModel.musicMuted.toggle()
                } label: {
                    Label(viewModel.musicMuted ? "Glasba izkl." : "Glasba", systemImage: viewModel.musicMuted ? "music.note.slash" : "music.note")
                }
                .buttonStyle(LobbyPillButtonStyle())

                Button {
                    viewModel.showRulesSheet = true
                } label: {
                    Label("Navodila", systemImage: "book.fill")
                }
                .buttonStyle(LobbyPillButtonStyle())
            }
        }
        .padding(.horizontal, 24)
    }

    private var resumeBanner: some View {
        HStack {
            Image(systemName: "clock.arrow.circlepath")
                .foregroundColor(AppTheme.goldAccent)
                .font(.title3)
            VStack(alignment: .leading, spacing: 2) {
                Text("Najdena je shranjena igra")
                    .font(.headline)
                    .foregroundColor(AppTheme.textPrimary)
                Text("Lahko nadaljuješ prejšnjo sejo ali začneš novo igro.")
                    .font(.caption)
                    .foregroundColor(AppTheme.textMuted)
            }
            Spacer()
            Button("Nadaljuj igro") {
                viewModel.resumeSavedGame()
            }
            .buttonStyle(.borderedProminent)
            .tint(AppTheme.successGreen)
        }
        .padding(14)
        .background(AppTheme.cardNavy)
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(AppTheme.goldAccent.opacity(0.6), lineWidth: 1.5))
        .clipShape(RoundedRectangle(cornerRadius: 14))
        .padding(.horizontal, 24)
    }

    private var playersSection: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                Text("Igralci za mizo (\(viewModel.state.players.count)/4)")
                    .font(.title3.bold())
                    .foregroundColor(AppTheme.textPrimary)
                Spacer()
                Button {
                    prepareDefaultsForNewPlayer()
                    showAddHuman = true
                } label: {
                    Label("Dodaj igralca", systemImage: "person.badge.plus")
                }
                .buttonStyle(.borderedProminent)
                .tint(Color(hex: 0xFF0284C7))
                .disabled(viewModel.state.players.count >= 4)

                Button {
                    prepareDefaultsForNewPlayer()
                    showAddBot = true
                } label: {
                    Label("Dodaj bota", systemImage: "cpu")
                }
                .buttonStyle(.borderedProminent)
                .tint(Color(hex: 0xFFD97706))
                .disabled(viewModel.state.players.count >= 4)
            }

            if viewModel.state.players.isEmpty {
                VStack(spacing: 10) {
                    Image(systemName: "person.3.sequence.fill")
                        .font(.system(size: 38))
                        .foregroundColor(AppTheme.textMuted)
                    Text("Še ni igralcev. Dodaj igralce na tablici, poveži telefone prek QR kode ali dodaj računalniške bote.")
                        .multilineTextAlignment(.center)
                        .foregroundColor(AppTheme.textMuted)
                        .font(.subheadline)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 36)
                .background(AppTheme.panelNavy)
                .clipShape(RoundedRectangle(cornerRadius: 14))
            } else {
                ForEach(viewModel.state.players) { player in
                    LobbyPlayerRow(
                        player: player,
                        allPlayers: viewModel.state.players,
                        onSeatChange: { seat in
                            viewModel.updatePlayer(playerId: player.id, seat: seat, color: nil)
                        },
                        onColorChange: { color in
                            viewModel.updatePlayer(playerId: player.id, seat: nil, color: color)
                        },
                        onRemove: {
                            viewModel.removePlayer(playerId: player.id)
                        }
                    )
                }
            }

            Button {
                viewModel.startGame()
            } label: {
                HStack {
                    Image(systemName: "play.fill")
                    Text("Začni igro")
                        .fontWeight(.bold)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 12)
            }
            .buttonStyle(.borderedProminent)
            .tint(AppTheme.successGreen)
            .disabled(viewModel.state.players.count < 2)
        }
        .padding(18)
        .background(AppTheme.panelNavy)
        .clipShape(RoundedRectangle(cornerRadius: 18))
    }

    private var connectionSection: some View {
        VStack(spacing: 14) {
            Text("Povezava telefonov")
                .font(.title3.bold())
                .foregroundColor(AppTheme.goldAccent)

            Text("Igralci lahko skenirajo QR kodo s telefonom v istem Wi-Fi omrežju.")
                .font(.caption)
                .multilineTextAlignment(.center)
                .foregroundColor(AppTheme.textMuted)

            if let qr = viewModel.qrImage {
                Image(uiImage: qr)
                    .interpolation(.none)
                    .resizable()
                    .scaledToFit()
                    .frame(width: 190, height: 190)
                    .padding(12)
                    .background(Color.white)
                    .clipShape(RoundedRectangle(cornerRadius: 14))
            }

            Text(viewModel.serverURL)
                .font(.system(.callout, design: .monospaced))
                .foregroundColor(AppTheme.textPrimary)
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(Color.black.opacity(0.3))
                .clipShape(RoundedRectangle(cornerRadius: 8))

            Button {
                viewModel.refreshServerAddress()
            } label: {
                Label("Osveži naslov", systemImage: "arrow.clockwise")
            }
            .buttonStyle(LobbyPillButtonStyle())
        }
        .padding(18)
        .background(AppTheme.panelNavy)
        .clipShape(RoundedRectangle(cornerRadius: 18))
    }

    private func prepareDefaultsForNewPlayer() {
        newName = ""
        let usedSeats = Set(viewModel.state.players.map { $0.seat })
        let usedColors = Set(viewModel.state.players.map { $0.color })
        chosenSeat = SeatPosition.allCases.first { !usedSeats.contains($0) } ?? .SPODAJ
        chosenColor = PlayerColor.allCases.first { !usedColors.contains($0) } ?? .RDECA
    }

    private func addPlayerSheet(isBot: Bool) -> some View {
        NavigationStack {
            Form {
                Section(isBot ? "Ime in težavnost bota" : "Ime lokalnega igralca") {
                    TextField(isBot ? "Ime bota (neobvezno)" : "Vnesi ime igralca", text: $newName)
                    if isBot {
                        Picker("Težavnost", selection: $chosenDifficulty) {
                            ForEach(BotDifficulty.allCases, id: \.self) { diff in
                                Text(diff.labelSl).tag(diff)
                            }
                        }
                        .pickerStyle(.segmented)
                    }
                }

                Section("Sedež ob mizi") {
                    Picker("Sedež", selection: $chosenSeat) {
                        ForEach(SeatPosition.allCases, id: \.self) { seat in
                            let taken = viewModel.state.players.contains { $0.seat == seat }
                            Text(taken ? "\(seat.labelSl) (zaseden)" : seat.labelSl).tag(seat)
                        }
                    }
                    .pickerStyle(.segmented)
                }

                Section("Barva figur") {
                    Picker("Barva", selection: $chosenColor) {
                        ForEach(PlayerColor.allCases, id: \.self) { color in
                            let taken = viewModel.state.players.contains { $0.color == color }
                            Text(taken ? "\(color.labelSl) (zasedena)" : color.labelSl).tag(color)
                        }
                    }
                    .pickerStyle(.segmented)
                }
            }
            .navigationTitle(isBot ? "Dodaj bota" : "Dodaj igralca")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Prekliči") {
                        showAddHuman = false
                        showAddBot = false
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Dodaj") {
                        if isBot {
                            viewModel.addBotPlayer(
                                name: newName,
                                seat: chosenSeat,
                                color: chosenColor,
                                difficulty: chosenDifficulty
                            )
                            showAddBot = false
                        } else {
                            viewModel.addLocalPlayer(
                                name: newName.isEmpty ? "Igralec \(viewModel.state.players.count + 1)" : newName,
                                seat: chosenSeat,
                                color: chosenColor
                            )
                            showAddHuman = false
                        }
                    }
                }
            }
        }
        .presentationDetents([.medium])
    }

    private func errorBanner(_ message: String) -> some View {
        Text(message)
            .font(.subheadline.bold())
            .foregroundColor(.white)
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
            .background(AppTheme.dangerRed)
            .clipShape(Capsule())
            .padding(.top, 12)
            .shadow(radius: 6)
    }
}

private struct LobbyPlayerRow: View {
    let player: PlayerState
    let allPlayers: [PlayerState]
    let onSeatChange: (SeatPosition) -> Void
    let onColorChange: (PlayerColor) -> Void
    let onRemove: () -> Void

    var body: some View {
        HStack(spacing: 12) {
            Circle()
                .fill(player.color.swiftUIColor)
                .frame(width: 24, height: 24)
                .overlay(Circle().stroke(Color.white, lineWidth: 1.5))

            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 6) {
                    Text(player.name)
                        .font(.headline)
                        .foregroundColor(AppTheme.textPrimary)
                    if player.isBot {
                        Text("BOT • \(player.botDifficulty.labelSl)")
                            .font(.caption2.bold())
                            .padding(.horizontal, 6)
                            .padding(.vertical, 2)
                            .background(AppTheme.goldAccent.opacity(0.25))
                            .foregroundColor(AppTheme.goldAccent)
                            .clipShape(Capsule())
                    }
                }
                Text("Sedež: \(player.seat.labelSl) • Barva: \(player.color.labelSl)")
                    .font(.caption)
                    .foregroundColor(AppTheme.textMuted)
            }

            Spacer()

            Menu {
                ForEach(SeatPosition.allCases, id: \.self) { seat in
                    Button(seat.labelSl) { onSeatChange(seat) }
                }
            } label: {
                Text(player.seat.labelSl)
                    .font(.caption.bold())
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(Color.white.opacity(0.1))
                    .foregroundColor(.white)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
            }

            Menu {
                ForEach(PlayerColor.allCases, id: \.self) { color in
                    Button(color.labelSl) { onColorChange(color) }
                }
            } label: {
                Text(player.color.labelSl)
                    .font(.caption.bold())
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(Color.white.opacity(0.1))
                    .foregroundColor(.white)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
            }

            Button(role: .destructive, action: onRemove) {
                Image(systemName: "trash")
                    .foregroundColor(AppTheme.dangerRed)
            }
            .padding(.leading, 4)
        }
        .padding(12)
        .background(AppTheme.cardNavy)
        .clipShape(RoundedRectangle(cornerRadius: 12))
    }
}

struct LobbyPillButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.subheadline.bold())
            .foregroundColor(AppTheme.textPrimary)
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
            .background(Color.white.opacity(configuration.isPressed ? 0.22 : 0.12))
            .clipShape(Capsule())
    }
}
