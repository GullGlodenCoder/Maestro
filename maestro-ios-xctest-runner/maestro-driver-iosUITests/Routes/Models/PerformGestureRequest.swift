import Foundation

struct PerformGestureRequest: Decodable {

    struct Keyframe: Decodable {
        let timeMs: Double
        let x: Double
        let y: Double
    }

    struct Pointer: Decodable {
        let pointerId: Int
        let keyframes: [Keyframe]
    }

    let pointers: [Pointer]
}
