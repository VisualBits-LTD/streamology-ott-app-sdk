import StreamologyAPI

/// Maps ApiError / NetworkError / ResponseValidationError to a user state. Offline is distinct
/// from other network failures; an offline *stream* is handled separately (LiveStream.isOffline).
struct UserFacingError: Equatable {
    let title: String
    let message: String
    let symbol: String

    init(_ error: Error) {
        switch error as? StreamologyError {
        case .network(let e)?:
            if e.isOffline {
                self = .init(title: "You're offline", message: "Check your network connection and try again.", symbol: "wifi.slash")
            } else if e.isTimeout {
                self = .init(title: "Request timed out", message: "The server took too long to respond.", symbol: "clock.badge.exclamationmark")
            } else {
                self = .init(title: "Can't reach the server", message: "Try again in a moment.", symbol: "exclamationmark.icloud")
            }
        case .api(let e)?:
            switch e.code {
            case .unauthenticated:
                self = .init(title: "Sign in required", message: "Your session has ended. Sign in again.", symbol: "person.crop.circle.badge.exclamationmark")
            case .forbidden:
                self = .init(title: "Not allowed", message: "Your account can't view this content.", symbol: "lock")
            case .notFound:
                self = .init(title: "Not found", message: "This item is no longer available.", symbol: "questionmark.folder")
            case .rateLimited:
                self = .init(title: "Too many requests", message: "Wait a moment and try again.", symbol: "hourglass")
            case .serviceUnavailable, .serverError:
                self = .init(title: "Service unavailable", message: "The service is having trouble. Try again soon.", symbol: "exclamationmark.triangle")
            default:
                self = .init(title: e.title, message: e.detail ?? "The request failed.", symbol: "exclamationmark.triangle")
            }
        case .responseValidation?:
            self = .init(title: "Unexpected response", message: "The server sent data this app doesn't understand.", symbol: "exclamationmark.triangle")
        case nil:
            self = .init(title: "Something went wrong", message: "Try again.", symbol: "exclamationmark.triangle")
        }
    }

    init(title: String, message: String, symbol: String) {
        self.title = title; self.message = message; self.symbol = symbol
    }
}

enum LoadState<Value> {
    case loading
    case loaded(Value)
    case failed(UserFacingError)
}
