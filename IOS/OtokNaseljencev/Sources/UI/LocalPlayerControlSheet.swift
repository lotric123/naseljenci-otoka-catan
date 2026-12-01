import SwiftUI

struct LocalPlayerControlSheet: View {
    @ObservedObject var viewModel: TabletViewModel
    @Environment(\.dismiss) private var dismiss

    @State private var selectedTab: ControlTab = .actions
    @State private var discardSelection: [ResourceType: Int] = [:]
    @State private var bankGiveResource: ResourceType = .LES
    @State private var bankReceiveResource: ResourceType = .GLINA
    @State private var tradeOffer: [ResourceType: Int] = [:]
    @State private var tradeRequest: [ResourceType: Int] = [:]
    @State private var tradeTargetPlayerId: String? = nil

    @State private var pendingMonopolyCardId: String? = nil
    @State private var pendingYopCardId: String? = nil
    @State private var yopFirstResource: ResourceType = .LES
    @State private var yopSecondResource: ResourceType = .GLINA

    enum ControlTab: String, CaseIterable {
        case actions = "Akcije"
        case devCards = "Razvojne"
        case trade = "Menjava"
    }

    private var state: GameState { viewModel.state }

    private var humanPlayers: [PlayerState] {
        state.players.filter { !$0.isBot }
    }

    private var currentPlayer: PlayerState? {
        if let id = viewModel.localControlPlayerId,
           let p = state.player(byId: id) {
            return p
        }
        return humanPlayers.first
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 12) {
                if humanPlayers.count > 1 {
                    playerSwitcher
                }

                if let player = currentPlayer {
                    playerHeader(player)
                    resourceHandRow(player)

                    if state.phase == .CAKANJE_NA_ODLAGANJE && state.pendingDiscardPlayerIds.contains(player.id) {
                        discardPanel(player)
                    } else {
                        Picker("Zavihek", selection: $selectedTab) {
                            ForEach(ControlTab.allCases, id: \.self) { tab in
                                Text(tab.rawValue).tag(tab)
                            }
                        }
                        .pickerStyle(.segmented)
                        .padding(.horizontal)

                        ScrollView {
                            switch selectedTab {
                            case .actions:
                                actionsSection(player)
                            case .devCards:
                                devCardsSection(player)
                            case .trade:
                                tradeSection(player)
                            }
                        }
                    }
                } else {
                    Text("Ni človeških igralcev.")
                        .foregroundColor(.secondary)
                }
            }
            .padding(.vertical, 12)
            .navigationTitle("Upravljanje igralca")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Zapri") { dismiss() }
                }
            }
        }
        .presentationDetents([.large])
    }

    private var playerSwitcher: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(humanPlayers) { p in
                    let selected = currentPlayer?.id == p.id
                    Button {
                        viewModel.localControlPlayerId = p.id
                        discardSelection = [:]
                    } label: {
                        HStack(spacing: 6) {
                            Circle().fill(p.color.swiftUIColor).frame(width: 10, height: 10)
                            Text(p.name).font(.caption.bold())
                        }
                        .padding(.horizontal, 10)
                        .padding(.vertical, 6)
                        .background(selected ? Color.accentColor : Color.secondary.opacity(0.2))
                        .foregroundColor(selected ? .white : .primary)
                        .clipShape(Capsule())
                    }
                }
            }
            .padding(.horizontal)
        }
    }

    private func playerHeader(_ player: PlayerState) -> some View {
        let isMyTurn = state.activePlayer?.id == player.id
        return HStack {
            Circle().fill(player.color.swiftUIColor).frame(width: 18, height: 18)
            Text(player.name).font(.headline)
            if isMyTurn {
                Text("NA VRSTI")
                    .font(.caption2.bold())
                    .padding(.horizontal, 8)
                    .padding(.vertical, 3)
                    .background(Color.green.opacity(0.25))
                    .foregroundColor(.green)
                    .clipShape(Capsule())
            }
            Spacer()
            Text("Točke: \(player.totalVictoryPoints) (skritih: \(player.hiddenVictoryPoints))")
                .font(.subheadline.bold())
        }
        .padding(.horizontal)
    }

    private func resourceHandRow(_ player: PlayerState) -> some View {
        HStack(spacing: 8) {
            ForEach(ResourceType.allCases, id: \.self) { res in
                VStack(spacing: 2) {
                    Text(res.shortEmoji)
                    Text("\(player.surovine[res] ?? 0)")
                        .font(.headline.bold())
                    Text(res.labelSl)
                        .font(.caption2)
                        .foregroundColor(.secondary)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 8)
                .background(res.swiftUIColor.opacity(0.16))
                .clipShape(RoundedRectangle(cornerRadius: 10))
            }
        }
        .padding(.horizontal)
    }

    private func discardPanel(_ player: PlayerState) -> some View {
        let required = player.totalResourceCount / 2
        let chosen = discardSelection.values.reduce(0, +)
        return VStack(spacing: 12) {
            Text("Vržena je bila 7! Odvreči moraš \(required) kart (izbrano: \(chosen)).")
                .font(.subheadline.bold())
                .foregroundColor(.orange)

            ForEach(ResourceType.allCases, id: \.self) { res in
                let maxOwned = player.surovine[res] ?? 0
                let current = discardSelection[res] ?? 0
                HStack {
                    Text("\(res.shortEmoji) \(res.labelSl) (\(maxOwned))")
                    Spacer()
                    Stepper("\(current)", value: Binding(
                        get: { discardSelection[res] ?? 0 },
                        set: { discardSelection[res] = min(maxOwned, max(0, $0)) }
                    ), in: 0...max(0, maxOwned))
                    .fixedSize()
                }
                .padding(.horizontal)
            }

            Button("Potrdi odlaganje") {
                viewModel.submitLocalCommand(.discardCards(playerId: player.id, cards: discardSelection))
                discardSelection = [:]
            }
            .buttonStyle(.borderedProminent)
            .tint(.orange)
            .disabled(chosen != required)
        }
        .padding()
    }

    private func actionsSection(_ player: PlayerState) -> some View {
        let isMyTurn = state.activePlayer?.id == player.id
        let intent = state.buildIntentByPlayer[player.id] ?? .NONE

        return VStack(spacing: 12) {
            if state.phase == .ZACETNA_POSTAVITEV_NASELJA || state.phase == .ZACETNA_POSTAVITEV_CESTE || state.phase == .PREMIK_ROPARJA || state.phase == .GRADNJA_CEST_KARTA {
                Text(isMyTurn ? "Tapni označeno mesto neposredno na igralni plošči." : "Počakaj na svojo potezo.")
                    .font(.subheadline)
                    .foregroundColor(.secondary)
                Button("Pokaži ploščo") { dismiss() }
                    .buttonStyle(.borderedProminent)
            } else if state.phase == .MET_KOCK {
                Button {
                    viewModel.submitLocalCommand(.rollDice(playerId: player.id))
                } label: {
                    Label("Vrzi kocki", systemImage: "dice.fill")
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 8)
                }
                .buttonStyle(.borderedProminent)
                .tint(.green)
                .disabled(!isMyTurn)
            } else if state.phase == .GLAVNA_FAZA {
                HStack(spacing: 10) {
                    intentButton("Cesta", subtitle: "🌲🧱", intent: .ROAD, activeIntent: intent, player: player, enabled: isMyTurn && BuildCosts.hasResources(player.surovine, cost: BuildCosts.road))
                    intentButton("Naselje", subtitle: "🌲🧱🐑🌾", intent: .SETTLEMENT, activeIntent: intent, player: player, enabled: isMyTurn && BuildCosts.hasResources(player.surovine, cost: BuildCosts.settlement))
                    intentButton("Mesto", subtitle: "🌾2 🪨3", intent: .CITY, activeIntent: intent, player: player, enabled: isMyTurn && BuildCosts.hasResources(player.surovine, cost: BuildCosts.city))
                }

                Button {
                    viewModel.submitLocalCommand(.buyDevCard(playerId: player.id))
                } label: {
                    HStack {
                        Text("Kupi razvojno karto (🐑🌾🪨)")
                        Spacer()
                        Text("V kupu: \(state.devCardDeck.count)")
                            .font(.caption)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 6)
                }
                .buttonStyle(.borderedProminent)
                .tint(.purple)
                .disabled(!isMyTurn || state.devCardDeck.isEmpty || !BuildCosts.hasResources(player.surovine, cost: BuildCosts.devCard))

                Divider()

                Button {
                    viewModel.submitLocalCommand(.endTurn(playerId: player.id))
                    dismiss()
                } label: {
                    Label("Zaključi potezo", systemImage: "checkmark.circle.fill")
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 8)
                }
                .buttonStyle(.borderedProminent)
                .tint(.blue)
                .disabled(!isMyTurn)
            }

            // Incoming player trades
            let incoming = state.activeTrades.filter {
                $0.fromPlayerId != player.id &&
                ($0.toPlayerId == nil || $0.toPlayerId == player.id) &&
                !$0.declinedByPlayerIds.contains(player.id)
            }
            if !incoming.isEmpty {
                Divider()
                Text("Prejete ponudbe za menjavo")
                    .font(.headline)
                ForEach(incoming) { trade in
                    incomingTradeRow(trade, responder: player)
                }
            }
        }
        .padding()
    }

    private func intentButton(
        _ title: String,
        subtitle: String,
        intent: BuildIntent,
        activeIntent: BuildIntent,
        player: PlayerState,
        enabled: Bool
    ) -> some View {
        let isSelected = activeIntent == intent
        return Button {
            let next: BuildIntent = isSelected ? .NONE : intent
            viewModel.submitLocalCommand(.selectBuildIntent(playerId: player.id, intent: next))
            if next != .NONE {
                dismiss()
            }
        } label: {
            VStack(spacing: 4) {
                Text(title).font(.subheadline.bold())
                Text(subtitle).font(.caption2)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 10)
        }
        .buttonStyle(.borderedProminent)
        .tint(isSelected ? .orange : .teal)
        .disabled(!enabled)
    }

    private func devCardsSection(_ player: PlayerState) -> some View {
        let isMyTurn = state.activePlayer?.id == player.id && state.phase == .GLAVNA_FAZA
        return VStack(alignment: .leading, spacing: 10) {
            if player.devCards.isEmpty {
                Text("Nimaš razvojnih kart.")
                    .foregroundColor(.secondary)
                    .padding()
            } else {
                ForEach(player.devCards) { card in
                    let playable = isMyTurn &&
                        !state.playedDevCardThisTurn &&
                        card.type != .TOCKA_ZMAGE &&
                        card.boughtOnTurn < state.turnNumber

                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text(card.type.labelSl).font(.headline)
                            Spacer()
                            if card.type != .TOCKA_ZMAGE {
                                Button("Odigraj") {
                                    triggerPlayDevCard(player: player, card: card)
                                }
                                .buttonStyle(.borderedProminent)
                                .disabled(!playable)
                            } else {
                                Text("Skrita +1 točka")
                                    .font(.caption.bold())
                                    .foregroundColor(.yellow)
                            }
                        }
                        Text(card.type.descriptionSl)
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                    .padding(12)
                    .background(Color.secondary.opacity(0.12))
                    .clipShape(RoundedRectangle(cornerRadius: 12))
                }
            }

            if pendingMonopolyCardId != nil {
                VStack(alignment: .leading, spacing: 8) {
                    Text("Izberi surovino za Monopol:")
                        .font(.subheadline.bold())
                    HStack {
                        ForEach(ResourceType.allCases, id: \.self) { res in
                            Button(res.labelSl) {
                                if let cId = pendingMonopolyCardId {
                                    viewModel.submitLocalCommand(.playDevCard(playerId: player.id, cardId: cId, monopolyResource: res, yearOfPlentyResources: []))
                                    pendingMonopolyCardId = nil
                                }
                            }
                            .buttonStyle(.borderedProminent)
                        }
                    }
                }
                .padding()
                .background(Color.orange.opacity(0.15))
                .clipShape(RoundedRectangle(cornerRadius: 12))
            }

            if pendingYopCardId != nil {
                VStack(alignment: .leading, spacing: 8) {
                    Text("Leto obilja — izberi 2 surovini:")
                        .font(.subheadline.bold())
                    Picker("1. surovina", selection: $yopFirstResource) {
                        ForEach(ResourceType.allCases, id: \.self) { Text($0.labelSl).tag($0) }
                    }
                    Picker("2. surovina", selection: $yopSecondResource) {
                        ForEach(ResourceType.allCases, id: \.self) { Text($0.labelSl).tag($0) }
                    }
                    Button("Vzemi surovini") {
                        if let cId = pendingYopCardId {
                            viewModel.submitLocalCommand(.playDevCard(playerId: player.id, cardId: cId, monopolyResource: nil, yearOfPlentyResources: [yopFirstResource, yopSecondResource]))
                            pendingYopCardId = nil
                        }
                    }
                    .buttonStyle(.borderedProminent)
                }
                .padding()
                .background(Color.green.opacity(0.15))
                .clipShape(RoundedRectangle(cornerRadius: 12))
            }
        }
        .padding(.horizontal)
    }

    private func triggerPlayDevCard(player: PlayerState, card: DevCardInHand) {
        switch card.type {
        case .MONOPOL:
            pendingMonopolyCardId = card.id
        case .LETO_OBILJA:
            pendingYopCardId = card.id
        case .VITEZ, .GRADNJA_CEST:
            viewModel.submitLocalCommand(.playDevCard(playerId: player.id, cardId: card.id, monopolyResource: nil, yearOfPlentyResources: []))
            dismiss()
        case .TOCKA_ZMAGE:
            break
        }
    }

    private func tradeSection(_ player: PlayerState) -> some View {
        let isMyTurn = state.activePlayer?.id == player.id && state.phase == .GLAVNA_FAZA
        let ratios = GameEngine.shared.tradeRatiosForPlayer(state, playerId: player.id)
        let ratio = ratios[bankGiveResource] ?? 4

        return VStack(alignment: .leading, spacing: 14) {
            Text("Menjava z banko / pristanišča")
                .font(.headline)

            HStack {
                Picker("Oddam", selection: $bankGiveResource) {
                    ForEach(ResourceType.allCases, id: \.self) { res in
                        Text("\(res.labelSl) (\(ratios[res] ?? 4):1)").tag(res)
                    }
                }
                Image(systemName: "arrow.right")
                Picker("Prejmem", selection: $bankReceiveResource) {
                    ForEach(ResourceType.allCases, id: \.self) { res in
                        Text(res.labelSl).tag(res)
                    }
                }
            }

            Button("Zamenjaj \(ratio)x \(bankGiveResource.labelSl) → 1x \(bankReceiveResource.labelSl)") {
                viewModel.submitLocalCommand(.bankTrade(
                    playerId: player.id,
                    giveResource: bankGiveResource,
                    giveAmount: ratio,
                    receiveResource: bankReceiveResource
                ))
            }
            .buttonStyle(.borderedProminent)
            .disabled(!isMyTurn || bankGiveResource == bankReceiveResource || (player.surovine[bankGiveResource] ?? 0) < ratio)

            Divider()

            Text("Menjava z igralci")
                .font(.headline)

            HStack(alignment: .top, spacing: 16) {
                VStack(alignment: .leading, spacing: 6) {
                    Text("Ponujam:").font(.caption.bold())
                    ForEach(ResourceType.allCases, id: \.self) { res in
                        Stepper("\(res.shortEmoji) \(tradeOffer[res] ?? 0)", value: Binding(
                            get: { tradeOffer[res] ?? 0 },
                            set: { tradeOffer[res] = min(player.surovine[res] ?? 0, max(0, $0)) }
                        ), in: 0...max(0, player.surovine[res] ?? 0))
                        .font(.caption)
                    }
                }
                VStack(alignment: .leading, spacing: 6) {
                    Text("Želim:").font(.caption.bold())
                    ForEach(ResourceType.allCases, id: \.self) { res in
                        Stepper("\(res.shortEmoji) \(tradeRequest[res] ?? 0)", value: Binding(
                            get: { tradeRequest[res] ?? 0 },
                            set: { tradeRequest[res] = max(0, min(6, $0)) }
                        ), in: 0...6)
                        .font(.caption)
                    }
                }
            }

            Button("Pošlji ponudbo vsem") {
                viewModel.submitLocalCommand(.proposeTrade(
                    playerId: player.id,
                    toPlayerId: tradeTargetPlayerId,
                    offer: tradeOffer,
                    request: tradeRequest
                ))
                tradeOffer = [:]
                tradeRequest = [:]
            }
            .buttonStyle(.borderedProminent)
            .tint(.indigo)
            .disabled(!isMyTurn || tradeOffer.values.reduce(0, +) == 0 || tradeRequest.values.reduce(0, +) == 0)

            let myTrades = state.activeTrades.filter { $0.fromPlayerId == player.id }
            ForEach(myTrades) { t in
                HStack {
                    Text("Aktivna ponudba (\(formatResMap(t.offer)) → \(formatResMap(t.request)))")
                        .font(.caption)
                    Spacer()
                    Button("Prekliči", role: .destructive) {
                        viewModel.submitLocalCommand(.cancelTrade(playerId: player.id, tradeId: t.id))
                    }
                    .controlSize(.small)
                }
            }
        }
        .padding(.horizontal)
    }

    private func incomingTradeRow(_ trade: TradeOffer, responder: PlayerState) -> some View {
        let proposerName = state.player(byId: trade.fromPlayerId)?.name ?? "Igralec"
        let canAfford = BuildCosts.hasResources(responder.surovine, cost: trade.request)
        return VStack(alignment: .leading, spacing: 6) {
            Text("\(proposerName) ponuja: \(formatResMap(trade.offer)) za: \(formatResMap(trade.request))")
                .font(.caption.bold())
            HStack {
                Button("Sprejmi") {
                    viewModel.submitLocalCommand(.respondTrade(playerId: responder.id, tradeId: trade.id, accept: true))
                }
                .buttonStyle(.borderedProminent)
                .tint(.green)
                .controlSize(.small)
                .disabled(!canAfford)

                Button("Zavrni") {
                    viewModel.submitLocalCommand(.respondTrade(playerId: responder.id, tradeId: trade.id, accept: false))
                }
                .buttonStyle(.bordered)
                .controlSize(.small)
            }
        }
        .padding(10)
        .background(Color.blue.opacity(0.14))
        .clipShape(RoundedRectangle(cornerRadius: 10))
    }

    private func formatResMap(_ map: [ResourceType: Int]) -> String {
        ResourceType.allCases.compactMap { res -> String? in
            let count = map[res] ?? 0
            return count > 0 ? "\(count)x\(res.shortEmoji)" : nil
        }.joined(separator: " ")
    }
}
