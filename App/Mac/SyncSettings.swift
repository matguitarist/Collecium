import AppKit
import AppShellDesign
import SwiftUI
import SyncKit

/// One collection on all the person's devices: with their Google account, or storage of their own.
struct SyncSettings: View {
    let model: LibraryModel
    private var sync: SyncKeeper { model.sync }

    var body: some View {
        Form {
            if sync.isOn { SyncOn(sync: sync) } else { SyncOff(sync: sync) }
        }
        .formStyle(.grouped).fitsContent()
    }
}

private struct SyncOff: View {
    let sync: SyncKeeper
    @State private var isBucketShown = false
    @State private var key = ""
    @State private var endpoint = ""
    @State private var bucket = ""
    @State private var accessKey = ""
    @State private var secret = ""
    @State private var passphrase = ""
    @State private var again = ""

    var body: some View {
        if sync.canUseDrive {
            Section {
                LabeledContent {
                    Button("Sign In…") { Task { await sync.useDrive(from: NSApp.keyWindow) } }.disabled(sync.isWorking)
                } label: {
                    Text("Google Drive")
                    Text("Sign in with the same account on each device. There’s nothing else to set up.")
                }
            } footer: {
                Text("Your collection is kept in a hidden folder of your Drive. Collecium can’t see your other files. There’s no passphrase, so Google could read it.")
            }
        }
        Section {
            DisclosureGroup("Your Own Storage", isExpanded: $isBucketShown) {
                switch sync.setup {
                case nil: bucketFields
                case .new: newPassphrase
                case .join: oldPassphrase
                }
            }
        } footer: {
            VStack(alignment: .leading, spacing: Space.sm) {
                if isBucketShown { Text("A bucket that works like Amazon S3, such as Cloudflare R2. Your collection is locked with a passphrase before it leaves this Mac.") }
                if let problem = sync.problem { Text(problem.words).foregroundStyle(.red) }
                if sync.isWorking { ProgressView().controlSize(.small) }
            }
        }
    }

    @ViewBuilder private var bucketFields: some View {
        TextField("Sync Key", text: $key, prompt: Text("From your other device"))
        if key.isEmpty {
            TextField("Address", text: $endpoint, prompt: Text(verbatim: "https://…"))
            TextField("Bucket", text: $bucket)
            TextField("Access Key", text: $accessKey)
            SecureField("Secret", text: $secret)
        }
        Button("Continue") { Task { await sync.check(.bucket(typed)) } }
            .disabled(sync.isWorking || (key.isEmpty && !typed.isUsable))
    }

    /// One that can't be read is one that can't be used, and says so.
    private var typed: SyncBucketKey {
        SyncBucketKey(text: key) ?? SyncBucketKey(endpoint: endpoint, bucket: bucket, accessKey: accessKey, secret: secret)
    }

    @ViewBuilder private var newPassphrase: some View {
        SecureField("New Passphrase", text: $passphrase)
        SecureField("Again", text: $again)
        Text("At least \(SyncKeeper.shortestPassphrase) characters. Write it down: without it, no one can open your collection there, not even you.")
            .font(.callout).foregroundStyle(.secondary)
        buttons(isReady: passphrase.count >= SyncKeeper.shortestPassphrase && passphrase == again)
    }

    @ViewBuilder private var oldPassphrase: some View {
        SecureField("Passphrase", text: $passphrase)
        Text("The one you chose on your other device.").font(.callout).foregroundStyle(.secondary)
        buttons(isReady: !passphrase.isEmpty)
    }

    private func buttons(isReady: Bool) -> some View {
        HStack {
            Button("Turn On Sync") { Task { await sync.finish(passphrase: passphrase) } }.disabled(!isReady || sync.isWorking)
            Button("Cancel") { sync.cancelSetup() }
        }
    }
}

private struct SyncOn: View {
    let sync: SyncKeeper
    @State private var isLeaving = false

    var body: some View {
        Section {
            LabeledContent {
                if sync.needsSignIn {
                    Button("Sign In…") { Task { await sync.useDrive(from: NSApp.keyWindow) } }.disabled(sync.isWorking)
                } else {
                    Button("Sync Now") { sync.syncNow() }.disabled(sync.status == .syncing)
                }
            } label: {
                sync.place?.title
                status
            }
            if case .bucket(let key) = sync.place {
                LabeledContent {
                    Button("Copy") {
                        NSPasteboard.general.clearContents()
                        NSPasteboard.general.setString(key.text, forType: .string)
                    }
                } label: {
                    Text("Sync Key")
                    Text("Paste it on your other device. Whoever has it can delete your files there, but not read them.")
                }
            }
        }
        Section {
            Button("Turn Off…") { isLeaving = true }
                .confirmationDialog("Turn Off Sync on This Mac?", isPresented: $isLeaving) {
                    Button("Turn Off") { sync.turnOff() }
                    Button("Cancel", role: .cancel) {}
                } message: {
                    Text("Your collection stays here and on your other devices. Changes no longer go from one to the other.")
                }
        }
    }

    private var status: Text {
        switch sync.status {
        case .off: Text(verbatim: "")
        case .syncing: Text("Syncing…")
        case .upToDate(let date): Text("Up to date at \(date.formatted(Date.FormatStyle(date: .omitted, time: .shortened, locale: .app)))")
        case .waiting: Text("Can’t be reached for now. Your changes wait here.")
        case .waitingForKeychain: Text("Waiting for this Mac to be unlocked.")
        case .stopped(let problem): Text(problem.words).foregroundStyle(.red)
        }
    }
}

extension SyncKeeper {
    var needsSignIn: Bool { place == .drive && status == .stopped(.signedOut) }
    /// It can't go on by itself.
    var isStopped: Bool { if case .stopped = status { true } else { false } }
}

private extension SyncKeeper.Place {
    var title: Text {
        switch self {
        case .drive: Text("Google Drive")
        case .bucket(let key): Text(verbatim: key.displayName)
        case .folder(let url): Text(verbatim: url.lastPathComponent)
        }
    }
}

extension SyncProblem {
    var words: LocalizedStringKey {
        switch self {
        case .offline: "It can’t be reached. Check that this Mac is online."
        case .signedOut: "Google asks you to sign in again."
        case .wrongPassphrase: "This passphrase doesn’t open it."
        case .wrongKey: "This key wasn’t accepted. Check that you copied all of it."
        case .notAllowed: "This key or account isn’t allowed to keep files there."
        case .noBucket: "There’s no bucket with this name."
        case .clockOff: "This Mac’s date or time is wrong. Correct it, then try again."
        case .full: "There’s no room left there."
        case .alreadyThere: "Another device set it up just now. Type its passphrase."
        case .noVault: "The files there are incomplete. Nothing was changed here."
        case .unreadableFile: "A file there is damaged. Nothing was changed here."
        case .newerFormat: "Another device has a newer Collecium. Update the app here."
        case .unexpected(let status, let reason): "It didn’t work (\(status) \(reason)). Try again later."
        }
    }
}
