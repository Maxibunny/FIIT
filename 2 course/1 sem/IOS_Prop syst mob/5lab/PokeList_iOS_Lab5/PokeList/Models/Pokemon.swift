import Foundation

// MARK: - Ответ API со списком

/// PokéAPI возвращает список в results, а next указывает на следующую страницу.
struct PokemonPage: Decodable {
    let next: URL?
    let results: [PokemonSummary]
}

/// Минимальные сведения о покемоне для каталога и избранного.
/// Codable нужен, чтобы сохранить этот объект на диск в JSON.
/// Hashable нужен, чтобы передавать объект в NavigationLink(value:).
struct PokemonSummary: Codable, Hashable, Identifiable {
    let name: String
    let url: String

    // Адрес каждой записи в API уникален, поэтому используем его как ID строки.
    var id: String { url }

    /// Идентификатор Pokémon берём из конца ссылки .../pokemon/25/.
    /// Это число используется для картинок и запроса подробной информации.
    var number: Int? {
        url.split(separator: "/").last.flatMap { Int($0) }
    }

    var displayName: String {
        name.replacingOccurrences(of: "-", with: " ").capitalized
    }

    var numberLabel: String {
        guard let number else { return "#—" }
        return String(format: "#%04d", number)
    }

    /// Миниатюры размещены в официальном репозитории спрайтов PokéAPI.
    /// Если изображения нет, интерфейс покажет значок-заглушку.
    var thumbnailURL: URL? {
        guard let number else { return nil }
        return URL(string: "https://raw.githubusercontent.com/PokeAPI/sprites/master/sprites/pokemon/\(number).png")
    }
}

// MARK: - Подробный ответ API

/// Набор полей /pokemon/{id}/, которые действительно используются на экране.
/// Лишние поля JSON декодер игнорирует, поэтому не нужно описывать весь ответ API.
struct PokemonDetails: Codable, Identifiable {
    let id: Int
    let name: String
    let height: Int           // В API — дециметры.
    let weight: Int           // В API — гектограммы.
    let baseExperience: Int?
    let sprites: PokemonSprites
    let types: [PokemonTypeSlot]
    let abilities: [PokemonAbilitySlot]
    let stats: [PokemonStatSlot]

    enum CodingKeys: String, CodingKey {
        case id, name, height, weight, sprites, types, abilities, stats
        case baseExperience = "base_experience"
    }

    /// Используем иллюстрацию лучшего качества; если её нет — обычный спрайт.
    var artworkURL: URL? {
        sprites.other?.officialArtwork?.frontDefault ?? sprites.frontDefault
    }

    var heightInMeters: Double { Double(height) / 10.0 }
    var weightInKilograms: Double { Double(weight) / 10.0 }
}

struct PokemonSprites: Codable {
    let frontDefault: URL?
    let other: PokemonOtherSprites?

    enum CodingKeys: String, CodingKey {
        case frontDefault = "front_default"
        case other
    }
}

struct PokemonOtherSprites: Codable {
    let officialArtwork: PokemonArtwork?

    // В JSON ключ с дефисом, поэтому обычное совпадение имен не работает.
    enum CodingKeys: String, CodingKey {
        case officialArtwork = "official-artwork"
    }
}

struct PokemonArtwork: Codable {
    let frontDefault: URL?

    enum CodingKeys: String, CodingKey {
        case frontDefault = "front_default"
    }
}

/// Именованный вложенный объект API: {"name": "electric", "url": "..."}.
struct PokemonNamedResource: Codable {
    let name: String
}

struct PokemonTypeSlot: Codable {
    let slot: Int
    let type: PokemonNamedResource
}

struct PokemonAbilitySlot: Codable {
    let isHidden: Bool
    let ability: PokemonNamedResource

    enum CodingKeys: String, CodingKey {
        case isHidden = "is_hidden"
        case ability
    }
}

struct PokemonStatSlot: Codable {
    let baseStat: Int
    let stat: PokemonNamedResource

    enum CodingKeys: String, CodingKey {
        case baseStat = "base_stat"
        case stat
    }
}

// MARK: - Данные, сохраняемые без интернета

/// В кеше лежат не зашитые примеры, а реальные результаты API и время их загрузки.
struct CatalogSnapshot: Codable {
    let updatedAt: Date
    let items: [PokemonSummary]
}
