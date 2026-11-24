import Foundation

// MARK: - Ответ API со списком

/// PokéAPI возвращает список в results, а next указывает на следующую страницу.
struct PokemonPage: Decodable {
    let count: Int // ЛАБА 6: сверяем итоговый объём, чтобы не записать неполную выдачу.
    let next: URL?
    let results: [PokemonSummary]
}

/// Минимальные сведения о покемоне для каталога и избранного.
/// Codable нужен для обмена с API и передачи данных между слоями.
/// Hashable нужен, чтобы передавать объект в NavigationLink(value:).
struct PokemonSummary: Codable, Hashable, Identifiable {
    let name: String
    let url: String

    // Адрес каждой записи в API уникален, поэтому используем его как ID строки.
    var id: String { url }

    /// Идентификатор Pokémon берём из конца ссылки .../pokemon/25/.
    /// Это число используется для картинок и запроса подробной информации.
    var number: Int? {
        guard let value = url.split(separator: "/").last.flatMap({ Int($0) }), value > 0 else {
            return nil
        }
        return value
    }

    /// ЛАБА 6 / 16. Не принимаем поддельные/битые ссылки в постоянную базу.
    /// Каталог PokéAPI использует HTTPS и путь /api/v2/pokemon/{id}/.
    var isValidAPIResource: Bool {
        guard PokemonDataValidation.isSlug(name),
              let address = URLComponents(string: url),
              address.scheme?.lowercased() == "https",
              address.host?.lowercased() == "pokeapi.co",
              address.port == nil, address.user == nil, address.password == nil,
              address.query == nil, address.fragment == nil,
              let number else { return false }
        return address.path == "/api/v2/pokemon/\(number)/"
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
        // Не загружаем произвольные адреса, даже если они пришли внутри JSON API.
        [sprites.other?.officialArtwork?.frontDefault, sprites.frontDefault]
            .compactMap { $0 }.first(where: PokemonDataValidation.isOfficialSpriteURL)
    }

    /// Ответ считается полным только при наличии типов и базовых характеристик.
    /// Неполный JSON не должен заменять ранее сохранённую карточку.
    var isValidForStorage: Bool {
        guard id > 0, PokemonDataValidation.isSlug(name),
              height >= 0, weight >= 0,
              baseExperience.map({ $0 >= 0 }) ?? true,
              !types.isEmpty, !stats.isEmpty,
              types.allSatisfy({ $0.slot > 0 && PokemonDataValidation.isSlug($0.type.name) }),
              Set(types.map(\.slot)).count == types.count,
              abilities.allSatisfy({ PokemonDataValidation.isSlug($0.ability.name) }),
              Set(abilities.map { $0.ability.name }).count == abilities.count,
              stats.allSatisfy({ $0.baseStat >= 0 && PokemonDataValidation.isSlug($0.stat.name) }),
              Set(stats.map { $0.stat.name }).count == stats.count else { return false }
        return true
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

// MARK: - ЛАБА 6 / 9. Снимок каталога, сохраняемый в Core Data

/// Core Data хранит загруженные элементы и время последнего успешного обновления.
struct CatalogSnapshot: Codable {
    let updatedAt: Date
    let items: [PokemonSummary]
}

// MARK: - ЛАБА 6. Проверка доверенных данных до записи и загрузки изображений

private enum PokemonDataValidation {
    /// ПокéAPI использует имена вида "mr-mime", "nidoran-f" и "pikachu".
    static func isSlug(_ text: String) -> Bool {
        guard !text.isEmpty, text.utf8.first != 45, text.utf8.last != 45 else { return false }
        return text.utf8.allSatisfy { (97...122).contains($0) || (48...57).contains($0) || $0 == 45 }
    }

    /// Все стандартные спрайты PokéAPI берутся из официального репозитория.
    static func isOfficialSpriteURL(_ url: URL) -> Bool {
        guard let parts = URLComponents(url: url, resolvingAgainstBaseURL: false),
              parts.scheme?.lowercased() == "https",
              parts.host?.lowercased() == "raw.githubusercontent.com",
              parts.port == nil, parts.user == nil, parts.password == nil,
              parts.query == nil, parts.fragment == nil else { return false }
        return parts.path.hasPrefix("/PokeAPI/sprites/master/sprites/pokemon/")
            && parts.path.hasSuffix(".png")
    }
}
