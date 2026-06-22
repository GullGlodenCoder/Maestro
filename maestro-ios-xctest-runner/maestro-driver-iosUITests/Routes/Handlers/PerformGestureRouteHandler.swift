import FlyingFox
import XCTest
import os

@MainActor
struct PerformGestureRouteHandler: HTTPHandler {
    private let logger = Logger(
        subsystem: Bundle.main.bundleIdentifier!,
        category: String(describing: Self.self)
    )

    func handleRequest(_ request: FlyingFox.HTTPRequest) async throws -> FlyingFox.HTTPResponse {
        guard let requestBody = try? await JSONDecoder().decode(PerformGestureRequest.self, from: request.bodyData) else {
            return AppError(type: .precondition, message: "incorrect request body provided for performGesture request").httpResponse
        }

        if requestBody.pointers.isEmpty {
            return AppError(type: .precondition, message: "performGesture requires at least one pointer").httpResponse
        }

        let style: EventRecord.Style = requestBody.pointers.count > 1 ? .multiFinger : .singeFinger
        let description = "performGesture with \(requestBody.pointers.count) pointer(s)"
        logger.info("\(description)")

        do {
            let (width, height) = ScreenSizeHelper.physicalScreenSize()
            let orientation = ScreenSizeHelper.currentInterfaceOrientation()

            try await EventTarget().dispatchEvent(description: description) {
                let record = EventRecord(orientation: orientation, style: style)
                for pointer in requestBody.pointers {
                    let keyframes = pointer.keyframes.map { keyframe in
                        (
                            point: ScreenSizeHelper.orientationAwarePoint(
                                width: width,
                                height: height,
                                point: CGPoint(x: keyframe.x, y: keyframe.y)
                            ),
                            offset: TimeInterval(keyframe.timeMs) / 1000.0
                        )
                    }
                    _ = record.addKeyframePath(keyframes)
                }
                return record
            }
            return HTTPResponse(statusCode: .ok)
        } catch let error {
            return AppError(message: "performGesture request failure. Error: \(error.localizedDescription)").httpResponse
        }
    }
}
