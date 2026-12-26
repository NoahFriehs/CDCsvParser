import Shared
import SwiftUI

@main
struct iOSApp: App {
    init() {
        // Before the launch ends: iOS takes the background task's handler only until then.
        MainViewControllerKt.onAppLaunch()
    }

    var body: some Scene {
        WindowGroup {
            // Compose draws edge to edge and handles the insets itself.
            ComposeView().ignoresSafeArea()
        }
    }
}

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
