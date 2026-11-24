import XCTest
@testable import PokeList

/// Проверяем обработку реальных полей JSON без обращения к серверу.
/// Тесты не требуют интернета и помогают быстро обнаружить ошибку в CodingKeys.
final class PokeListTests: XCTestCase {

    func testSummaryReadsNumberFromAPIURL() throws {
        let item = PokemonSummary(name: "mr-mime", url: "https://pokeapi.co/api/v2/pokemon/122/")
        XCTAssertEqual(item.number, 122)
        XCTAssertEqual(item.displayName, "Mr Mime")
        XCTAssertEqual(item.numberLabel, "#0122")
    }

    func testCatalogPageDecoding() throws {
        let json = """
        {
          "count": 2,
          "next": null,
          "results": [
            {"name":"bulbasaur","url":"https://pokeapi.co/api/v2/pokemon/1/"},
            {"name":"ivysaur","url":"https://pokeapi.co/api/v2/pokemon/2/"}
          ]
        }
        """.data(using: .utf8)!

        let page = try JSONDecoder().decode(PokemonPage.self, from: json)
        XCTAssertNil(page.next)
        XCTAssertEqual(page.results.map(\.number), [1, 2])
    }

    func testPokemonDetailsDecodingAndConversions() throws {
        let json = """
        {
          "id": 25, "name": "pikachu", "height": 4, "weight": 60,
          "base_experience": 112,
          "sprites": {
            "front_default": "https://example.org/pikachu.png",
            "other": {"official-artwork": {"front_default": "https://example.org/art.png"}}
          },
          "types": [{"slot": 1, "type": {"name": "electric"}}],
          "abilities": [{"is_hidden": false, "ability": {"name": "static"}}],
          "stats": [{"base_stat": 90, "stat": {"name": "speed"}}]
        }
        """.data(using: .utf8)!

        let pokemon = try JSONDecoder().decode(PokemonDetails.self, from: json)
        XCTAssertEqual(pokemon.id, 25)
        XCTAssertEqual(pokemon.heightInMeters, 0.4, accuracy: 0.0001)
        XCTAssertEqual(pokemon.weightInKilograms, 6.0, accuracy: 0.0001)
        XCTAssertEqual(pokemon.artworkURL?.absoluteString, "https://example.org/art.png")
        XCTAssertEqual(pokemon.types.first?.type.name, "electric")
        XCTAssertEqual(pokemon.abilities.first?.ability.name, "static")
        XCTAssertEqual(pokemon.stats.first?.baseStat, 90)
    }

    func testSavedCatalogRoundTrip() throws {
        let snapshot = CatalogSnapshot(updatedAt: Date(timeIntervalSince1970: 100),
                                       items: [PokemonSummary(name: "pikachu", url: "https://pokeapi.co/api/v2/pokemon/25/")])
        let data = try JSONEncoder().encode(snapshot)
        let restored = try JSONDecoder().decode(CatalogSnapshot.self, from: data)
        XCTAssertEqual(restored.items.first?.number, 25)
        XCTAssertEqual(restored.updatedAt, snapshot.updatedAt)
    }
}
