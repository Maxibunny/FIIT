import SwiftUI

/// Переводим распространённые типы/статистики на русский язык.
/// Весь набор приходит на английском в самом PokéAPI.
enum PokemonAppearance {
    static func typeName(_ english: String) -> String {
        let names = [
            "normal": "Обычный", "fire": "Огонь", "water": "Вода",
            "electric": "Электро", "grass": "Трава", "ice": "Лёд",
            "fighting": "Боевой", "poison": "Яд", "ground": "Земля",
            "flying": "Летучий", "psychic": "Психо", "bug": "Жук",
            "rock": "Камень", "ghost": "Призрак", "dragon": "Дракон",
            "dark": "Тьма", "steel": "Сталь", "fairy": "Фея"
        ]
        return names[english] ?? english.capitalized
    }

    // Цвет — только оформление интерфейса, в Core Data не записывается.
    static func typeColor(_ english: String) -> Color {
        switch english {
        case "fire": return .orange
        case "water": return .blue
        case "grass": return .green
        case "electric": return .yellow
        case "ice": return .cyan
        case "fighting": return .red
        case "poison": return .purple
        case "ground": return .brown
        case "flying": return .indigo
        case "psychic": return .pink
        case "bug": return .mint
        case "rock": return .gray
        case "ghost": return .purple
        case "dragon": return .indigo
        case "dark": return .black
        case "steel": return .gray
        case "fairy": return .pink
        default: return .secondary
        }
    }

    static func statName(_ english: String) -> String {
        switch english {
        case "hp": return "Здоровье (HP)"
        case "attack": return "Атака"
        case "defense": return "Защита"
        case "special-attack": return "Спец. атака"
        case "special-defense": return "Спец. защита"
        case "speed": return "Скорость"
        default: return english.capitalized
        }
    }

    // "compound-name" превращается в читаемый заголовок.
    static func readableName(_ source: String) -> String {
        source.replacingOccurrences(of: "-", with: " ").capitalized
    }
}
