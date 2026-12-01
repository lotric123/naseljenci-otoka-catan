import SwiftUI

@main
struct OtokNaseljencevApp: App {
    @StateObject private var viewModel = TabletViewModel()
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            Group {
                if viewModel.state.phase == .LOBBY {
                    LobbyScreen(viewModel: viewModel)
                } else {
                    BoardScreen(viewModel: viewModel)
                }
            }
            .preferredColorScheme(.dark)
            .statusBarHidden(true)
            .onAppear {
                viewModel.onAppear()
            }
            .onChange(of: scenePhase) { newPhase in
                switch newPhase {
                case .background:
                    viewModel.onBackground()
                case .active:
                    viewModel.onForeground()
                default:
                    break
                }
            }
        }
    }
}
