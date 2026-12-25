import Shared
import SwiftUI
import UIKit

@main
struct iOSApp: App {
    init() {
        MainViewControllerKt.registerShareHandler(handler: NativeShareHandler())
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
                .onOpenURL { url in
                    _ = MainViewControllerKt.handleIncomingUrl(url: url.absoluteString)
                }
        }
    }
}

private final class NativeShareHandler: NSObject, IosShareHandler {
    func share(subject: String, text: String) -> Bool {
        guard let presenter = Self.topViewController() else { return false }
        let sheet = UIActivityViewController(activityItems: [text], applicationActivities: nil)
        if !subject.isEmpty {
            sheet.setValue(subject, forKey: "subject")
        }
        if let popover = sheet.popoverPresentationController {
            popover.sourceView = presenter.view
            popover.sourceRect = CGRect(
                x: presenter.view.bounds.midX,
                y: presenter.view.bounds.midY,
                width: 0,
                height: 0
            )
            popover.permittedArrowDirections = []
        }
        presenter.present(sheet, animated: true)
        return true
    }

    private static func topViewController() -> UIViewController? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let window = scenes.flatMap { $0.windows }.first { $0.isKeyWindow }
            ?? scenes.flatMap { $0.windows }.first
        var top = window?.rootViewController
        while let presented = top?.presentedViewController {
            top = presented
        }
        return top
    }
}
