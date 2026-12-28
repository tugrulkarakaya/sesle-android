import Foundation
import SesleCore

extension Vault {
    static func hasTransferKey(_ name: String) throws -> Bool {
        do { _ = try secret(name); return true }
        catch Failure.missingKey { return false }
    }

    /// Only application provider accounts, never sync passwords or private storage keys.
    static func transferKeys(_ prefs: Preferences) throws -> [TransferKey] {
        var results = [TransferKey]()
        for provider in WritingProvider.allCases {
            let hosts: Set<String>
            if provider == .worker {
                let routes = WritingTask.allCases.map { prefs.route($0).workerURL }
                hosts = Set((routes + [prefs.workerURL]).filter { !$0.isEmpty }.map { $0.lowercased() })
            } else { hosts = [""] }
            for host in hosts.sorted() {
                for separate in [false, true] {
                    let route = WritingRoute(provider, "", workerURL: host, separateKey: separate)
                    do {
                        let value = try secret(route.account)
                        results.append(try TransferKey(service: provider, key: value, host: host.isEmpty ? nil : host,
                                                       writingOnly: separate))
                    } catch Failure.missingKey { continue }
                }
            }
        }
        return results
    }
}

extension Studio {
    func applyTransfer(library: LibrarySnapshot, settings: TransferSettings?, keys: [TransferKey],
                       replace: Set<String>) throws {
        guard !busy, !blocked else { throw LibraryError.access }
        var next = data
        next.library = library
        var previous: [(String,String?)] = []
        do {
            for item in keys {
                let old: String?
                do { old = try Vault.secret(item.account) }
                catch Vault.Failure.missingKey { old = nil }
                guard old == nil || replace.contains(item.account) else { throw LibraryError.changedFile }
                if item.host != nil { next.preferences.resetWorkerVerification() }
                if let host = item.host, next.preferences.workerURL.isEmpty {
                    next.preferences.workerURL = host
                }
                try Vault.saveSecret(item.key, name: item.account)
                previous.append((item.account, old))
            }
            if let settings { next.preferences = try settings.applying(to: next.preferences, keys: keys) }
            guard save(next) else { throw LibraryError.access }
            if !keys.isEmpty || settings != nil { connectionChanged() }
        } catch {
            for (account, prior) in previous {
                if let prior { try? Vault.saveSecret(prior, name: account) }
                else { try? Vault.remove(account) }
            }
            throw error
        }
    }
}
