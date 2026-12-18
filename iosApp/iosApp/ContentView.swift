import Shared
import SwiftUI
import UIKit

/// The Compose app, hosted as a UIKit view controller.
struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

struct ContentView: View {
    var body: some View {
        // Edge to edge: Compose keeps clear of the notch, the home indicator
        // and the keyboard through its own window insets.
        ComposeView()
            .ignoresSafeArea(.all)
    }
}
