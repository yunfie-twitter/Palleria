import SwiftUI
import ComposeApp

/// Appends a line to `Documents/swift-trace.log` in the app sandbox. Used to localize the iOS
/// startup crash: unlike `NSLog` (which does not reach the unified log or `simctl` console for a
/// dying process), a synchronous file write survives the crash and is readable from the app
/// container with `simctl get_app_container`.
func traceSwift(_ stage: String) {
    guard let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first else { return }
    let url = docs.appendingPathComponent("swift-trace.log")
    let line = stage + "\n"
    if let handle = try? FileHandle(forWritingTo: url) {
        handle.seekToEndOfFile()
        handle.write(Data(line.utf8))
        try? handle.close()
    } else {
        try? line.write(to: url, atomically: true, encoding: .utf8)
    }
}

@main
struct iOSApp: App {
    init() {
        // Catch Objective-C exceptions that abort the process before any Kotlin frame runs; the
        // Kotlin `setUnhandledExceptionHook` never sees these. Records name + reason to the trace.
        NSSetUncaughtExceptionHandler { exception in
            traceSwift("NSException: \(exception.name.rawValue): \(exception.reason ?? "<no reason>")")
        }
        traceSwift("app init")
    }

    var body: some Scene {
        WindowGroup {
            ComposeView()
                .ignoresSafeArea(.all, edges: .all)
                .onOpenURL { url in
                    // OAuth コールバック等のディープリンクを Kotlin 側へ中継する。
                    // App() 側の LaunchedEffect が IncomingLinkBridge を購読して
                    // viewModel.handleIncomingIntent に渡す。
                    traceSwift("onOpenURL: \(url.absoluteString)")
                    IncomingLinkBridge.shared.deliver(url: url.absoluteString)
                }
        }
    }
}

/// Bridges the Kotlin `MainViewController()` (exported as `MainViewControllerKt`) into SwiftUI.
struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        traceSwift("makeUIViewController: entering")
        // Prove the Kotlin framework entry runs at all before constructing the real VC.
        let probe = MainViewControllerKt.startupProbe()
        traceSwift("makeUIViewController: probe returned \(probe)")
        let controller = MainViewControllerKt.MainViewController()
        traceSwift("makeUIViewController: returned Kotlin VC")
        return controller
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
