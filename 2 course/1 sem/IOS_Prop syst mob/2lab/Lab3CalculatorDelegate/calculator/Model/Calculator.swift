//
//  Calculator.swift
//  calculator
//
//  Created by Илья Лошкарёв on 21.09.17.
//  Copyright © 2017 Илья Лошкарёв. All rights reserved.
//

import Foundation


/// Доступные операции
public enum Operation: String {
    case add = "+",
    sub = "-",
    mul = "×",
    div = "÷",
    sign = "±",
    perc = "%"
}


/// Протокол калькулятора
public protocol Calculator: class { // можно реализовывать только в ссылочном типе
    
    /// Представитель – объект, реагирующий на изменение внутреннего состояния калькулятора
    var delegate: CalculatorDelegate? { get set }
    
    /// Инициализатор
    /// `inputLength` – максимальная длина поля ввода (количество символов)
    /// `fractionLength` – максимальное количество знаков после заятой
    init(inputLength len: UInt, maxFraction frac: UInt)
    
    // Хранимое выражение: <левое значение> <операция> <правое значение>
    
    /// Левое значение - обычно хранит результат предыдущей операции
    var result: Double? { get }
    
    /// Текущая операция
    var operation: Operation? { get }
    
    /// Правое значение - к нему пользователь добавляет цифры
    var input: Double? { get }
    
    /// Добавить цифру к правому значению
    func addDigit(_ d: Int)
    
    /// Добавить точку к правому значению
    func addPoint()
    
    /// Правое значение содержит точку
    var hasPoint: Bool { get }
    
    /// Количество текущих знаков после запятой в правом значении
    var fractionDigits: UInt { get }
    
    /// Добавить операцию, если операция уже задана,
    /// вычислить предыдущее значение
    func addOperation(_ op: Operation)
    
    /// Вычислить значение выражения и записать его в левое значение
    func compute()
    
    /// Очистить правое значение
    func clear()
    
    /// Очистить всё выражение
    func reset()
}


/// Реализация модели калькулятора.
///
/// Модель хранит десятичный ввод строкой, чтобы корректно сохранять состояние
/// вроде `1.` и количество введённых знаков после точки. Наружу значения
/// предоставляются как `Double`, как того требует протокол `Calculator`.
public final class CalculatorModel: Calculator {
    
    public weak var delegate: CalculatorDelegate?
    
    public private(set) var result: Double?
    public private(set) var operation: Operation?
    
    public var input: Double? {
        guard !inputBuffer.isEmpty else { return nil }
        return Double(inputBuffer)
    }
    
    public var hasPoint: Bool {
        return inputBuffer.contains(".")
    }
    
    public var fractionDigits: UInt {
        guard let pointIndex = inputBuffer.firstIndex(of: ".") else { return 0 }
        return UInt(inputBuffer.distance(from: inputBuffer.index(after: pointIndex),
                                         to: inputBuffer.endIndex))
    }
    
    private let maximumInputLength: UInt
    private let maximumFractionDigits: UInt
    
    /// Текущее правое значение в форме, удобной для посимвольного ввода.
    private var inputBuffer = ""
    
    /// Нужна для корректного отображения значения после `clear()`.
    private var resultPrecision: UInt = 0
    
    public required init(inputLength len: UInt, maxFraction frac: UInt) {
        maximumInputLength = len
        maximumFractionDigits = frac
    }
    
    public func addDigit(_ d: Int) {
        guard (0...9).contains(d) else { return }
        
        beginNewExpressionIfNeeded()
        
        if hasPoint && fractionDigits >= maximumFractionDigits {
            notifyOverflow()
            return
        }
        
        var candidate = inputBuffer
        
        if candidate.isEmpty {
            candidate = String(d)
        } else if candidate == "0" {
            if d != 0 { candidate = String(d) }
        } else if candidate == "-0" {
            if d != 0 { candidate = "-" + String(d) }
        } else {
            candidate.append(String(d))
        }
        
        guard fitsInputLength(candidate) else {
            notifyOverflow()
            return
        }
        
        inputBuffer = candidate
        notifyInputUpdated()
    }
    
    public func addPoint() {
        beginNewExpressionIfNeeded()
        
        guard !hasPoint else { return }
        
        let candidate = inputBuffer.isEmpty ? "0." : inputBuffer + "."
        guard fitsInputLength(candidate) else {
            notifyOverflow()
            return
        }
        
        inputBuffer = candidate
        notifyInputUpdated()
    }
    
    public func addOperation(_ op: Operation) {
        switch op {
        case .sign:
            applySign()
            return
        case .perc:
            applyPercent()
            return
        case .add, .sub, .mul, .div:
            break
        }
        
        // Если уже есть бинарная операция и введён второй операнд,
        // сначала завершаем предыдущее вычисление.
        if operation != nil && input != nil {
            guard computeBinaryExpression(notifyDelegate: true) else { return }
        } else if operation == nil, let currentInput = input {
            // Первый операнд переносим в левую часть выражения.
            result = currentInput
            resultPrecision = fractionDigits
            inputBuffer = ""
        }
        
        // Операция без значения не создаёт выражение.
        guard result != nil else { return }
        
        // Если второй операнд ещё не вводили, новая операция просто заменяет старую.
        operation = op
    }
    
    public func compute() {
        if operation != nil {
            _ = computeBinaryExpression(notifyDelegate: true)
            return
        }
        
        // Нажатие '=' после единственного введённого числа сохраняет его как результат.
        if let currentInput = input {
            result = currentInput
            resultPrecision = fractionDigits
            inputBuffer = ""
            notifyResultUpdated()
        }
    }
    
    public func clear() {
        inputBuffer = ""
        delegate?.calculatorDidClear(self,
                                     withDefaultValue: result,
                                     defaultPrecision: result == nil ? nil : resultPrecision)
    }
    
    public func reset() {
        result = nil
        operation = nil
        inputBuffer = ""
        resultPrecision = 0
        delegate?.calculatorDidClear(self, withDefaultValue: nil, defaultPrecision: nil)
    }
    
    // MARK: - Binary operations
    
    @discardableResult
    private func computeBinaryExpression(notifyDelegate: Bool) -> Bool {
        guard let left = result,
              let op = operation,
              let right = input else {
            return false
        }
        
        let value: Double
        
        switch op {
        case .add:
            value = left + right
        case .sub:
            value = left - right
        case .mul:
            value = left * right
        case .div:
            guard right != 0 else {
                delegate?.calculatorDidNotCompute(self, withError: "Division by zero")
                return false
            }
            value = left / right
        case .sign, .perc:
            // Эти операции выполняются сразу в addOperation(_:),
            // поэтому бинарного выражения с ними быть не должно.
            return false
        }
        
        guard value.isFinite else {
            delegate?.calculatorDidNotCompute(self, withError: "Result is out of range")
            return false
        }
        
        result = value
        resultPrecision = displayPrecision(for: value)
        operation = nil
        inputBuffer = ""
        
        if notifyDelegate {
            notifyResultUpdated()
        }
        return true
    }
    
    // MARK: - Unary operations
    
    private func applySign() {
        if let currentInput = input {
            // Не создаём отрицательный ноль.
            guard currentInput != 0 else {
                notifyInputUpdated()
                return
            }
            
            let candidate: String
            if inputBuffer.hasPrefix("-") {
                candidate = String(inputBuffer.dropFirst())
            } else {
                candidate = "-" + inputBuffer
            }
            
            guard fitsInputLength(candidate) else {
                notifyOverflow()
                return
            }
            
            inputBuffer = candidate
            notifyInputUpdated()
            return
        }
        
        if let currentResult = result {
            result = -currentResult
            notifyResultUpdated()
        }
    }
    
    private func applyPercent() {
        if input != nil {
            let candidate = shiftedTwoDecimalPlacesLeft(inputBuffer)
            guard fitsInputLength(candidate) else {
                notifyOverflow()
                return
            }
            
            inputBuffer = candidate
            notifyInputUpdated()
            return
        }
        
        if let currentResult = result {
            let value = currentResult / 100.0
            guard value.isFinite else {
                delegate?.calculatorDidNotCompute(self, withError: "Result is out of range")
                return
            }
            result = value
            resultPrecision = displayPrecision(for: value)
            notifyResultUpdated()
        }
    }
    
    // MARK: - Input helpers
    
    /// После завершённого вычисления ввод новой цифры начинает новое выражение.
    private func beginNewExpressionIfNeeded() {
        if operation == nil && result != nil && inputBuffer.isEmpty {
            result = nil
            resultPrecision = 0
        }
    }
    
    private func fitsInputLength(_ value: String) -> Bool {
        return UInt(value.count) <= maximumInputLength
    }
    
    private func notifyOverflow() {
        delegate?.calculatorDidInputOverflow(self)
    }
    
    private func notifyInputUpdated() {
        guard let currentInput = input else { return }
        delegate?.calculatorDidUpdateValue(self,
                                           with: currentInput,
                                           valuePrecision: fractionDigits)
    }
    
    private func notifyResultUpdated() {
        guard let currentResult = result else { return }
        delegate?.calculatorDidUpdateValue(self,
                                           with: currentResult,
                                           valuePrecision: resultPrecision)
    }

    /// Количество знаков, которое нужно показать для вычисленного результата.
    /// UI исходного проекта использует `minimumFractionDigits`, поэтому модель
    /// должна передать ненулевую точность для дробного результата.
    private func displayPrecision(for value: Double) -> UInt {
        guard maximumFractionDigits > 0 else { return 0 }

        // Double надёжно хранит около 15 значащих десятичных цифр; большее
        // количество знаков здесь только проявляло бы двоичные погрешности.
        let places = Int(min(maximumFractionDigits, 15))
        let formatted = String(format: "%.*f", locale: Locale(identifier: "en_US_POSIX"), arguments: [places, abs(value)])

        guard let point = formatted.firstIndex(of: ".") else { return 0 }
        var fraction = String(formatted[formatted.index(after: point)...])
        while fraction.last == "0" {
            fraction.removeLast()
        }
        return UInt(fraction.count)
    }
    
    /// Деление десятичного ввода на 100 без промежуточных ошибок Double.
    /// Например: `"50" -> "0.5"`, `"1.2" -> "0.012"`.
    private func shiftedTwoDecimalPlacesLeft(_ source: String) -> String {
        let negative = source.hasPrefix("-")
        let value = negative ? String(source.dropFirst()) : source
        
        // Ввод никогда не хранит экспоненциальную запись, поэтому достаточно
        // работать с десятичной точкой напрямую.
        let parts = value.split(separator: ".", omittingEmptySubsequences: false)
        var digits = String(parts[0])
        let oldFractionCount: Int
        
        if parts.count > 1 {
            let fractionalPart = String(parts[1])
            digits += fractionalPart
            oldFractionCount = fractionalPart.count
        } else {
            oldFractionCount = 0
        }
        
        // Убираем ведущие нули только для вычисления позиции точки.
        // Затем достраиваем слева нужное количество нулей.
        let newFractionCount = oldFractionCount + 2
        if digits.isEmpty { digits = "0" }
        
        if digits.count <= newFractionCount {
            digits = String(repeating: "0", count: newFractionCount - digits.count + 1) + digits
        }
        
        let point = digits.index(digits.endIndex, offsetBy: -newFractionCount)
        var shifted = String(digits[..<point]) + "." + String(digits[point...])
        shifted = normalizeDecimalString(shifted)
        
        if negative && shifted != "0" {
            shifted = "-" + shifted
        }
        return shifted
    }
    
    private func normalizeDecimalString(_ source: String) -> String {
        var value = source
        
        // Удаляем лишние ведущие нули в целой части, оставляя хотя бы один.
        while value.count > 1,
              value.hasPrefix("0"),
              value[value.index(after: value.startIndex)] != "." {
            value.removeFirst()
        }
        
        if value.contains(".") {
            while value.last == "0" {
                value.removeLast()
            }
            if value.last == "." {
                value.removeLast()
            }
        }
        
        return value.isEmpty ? "0" : value
    }
}
