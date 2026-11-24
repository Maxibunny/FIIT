import Foundation

// MARK: - Base game protocol

/// Общий интерфейс любой игры.
///
/// Protocol в Swift похож на interface в Kotlin: он описывает,
/// ЧТО объект должен уметь делать, но не навязывает конкретную реализацию.
public protocol Game: AnyObject {
    var name: String { get }
    func play()
}

// MARK: - Delegate

/// Базовый delegate игры.
///
/// Delegate — объект, которому игра сообщает о важных событиях.
/// Сама игровая логика не обязана знать, КАК именно событие будет показано:
/// в консоли, в UI, в файле и т. д.
public protocol GameDelegate: AnyObject {
    func gameDidStart(_ game: Game)
    func gameDidEnd(_ game: Game)
}

/// Default implementation позволяет конкретному delegate реализовывать
/// только те события, которые ему действительно нужны.
extension GameDelegate {
    public func gameDidStart(_ game: Game) {}
    public func gameDidEnd(_ game: Game) {}
}
